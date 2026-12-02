package pt.banksheists;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pt.banksheists.BanksHeists.Kind;
import pt.banksheists.BanksHeists.Station;
import pt.banksheists.HeistData.*;
import static pt.banksheists.HeistData.SLOTS;

final class Game {
    private static final int CLOCK=20, BOARD_LIMIT=8, PUBLIC_BOUNDARY=24;
    private static final long SESSION_TICKS=5*60*20;
    private static final Map<MinecraftServer,Runtime> RUNTIMES=new WeakHashMap<>();
    private Game() {}

    private static final class Runtime {
        final Map<UUID,Session> sessions=new HashMap<>();
        final Map<UUID,Attempt> attempts=new HashMap<>();
        final Map<UUID,UUID> escorts=new HashMap<>();
        final Map<UUID,Integer> combatUntil=new HashMap<>();
    }
    private static final class Session {
        final UUID id=UUID.randomUUID();
        final Site anchor;
        final long expires;
        Site selected;
        String screen;
        final Map<Integer,Site> vaults=new HashMap<>();
        final Map<Integer,UUID> rows=new HashMap<>();
        int page, lastTick, requests;
        Session(ServerPlayer actor,BlockPos pos,String screen){
            anchor=Site.at(actor,pos);this.screen=screen;selected=anchor;
            expires=(long)actor.getServer().getTickCount()+SESSION_TICKS;
        }
    }
    private static final class Attempt {
        final UUID bag=UUID.randomUUID();
        final Site site;
        final boolean treasury;
        final int start;
        int deadline;
        int target, aligned, misses;
        boolean escaping;
        final Map<Integer,Loot> selection=new LinkedHashMap<>();
        Attempt(ServerPlayer player,Site site,boolean treasury){
            this.site=site;this.treasury=treasury;start=player.getServer().getTickCount();
            deadline=start+35*CLOCK;nextTarget(player);
        }
        void nextTarget(ServerPlayer p){target=1+p.getRandom().nextInt(7);}
    }

    private static Runtime runtime(MinecraftServer s){return RUNTIMES.computeIfAbsent(s,key->new Runtime());}
    private static Runtime runtime(ServerPlayer p){return runtime(p.getServer());}
    private static long now(){return System.currentTimeMillis();}
    private static void warn(ServerPlayer p,String text){p.displayClientMessage(Component.literal(text),true);}
    static Rejected fail(String text){return new Rejected(text);}
    static final class Rejected extends IllegalStateException {
        Rejected(String message){super(message);}
    }
    private static boolean eligible(ServerPlayer p){return p.isAlive()&&!p.isSpectator()&&!Integrations.restrained(p);}
    private static boolean sameLevel(ServerPlayer p,Site s){return Site.at(p,s.pos()).equals(s);}
    private static boolean near(ServerPlayer p,Site s,double r){
        return sameLevel(p,s)&&p.distanceToSqr(Vec3.atCenterOf(s.pos()))<=r*r;
    }
    private static boolean isBoard(BlockState state){
        return Integrations.loaded("contracts")&&BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("contracts")
            &&state.getBlock() instanceof pt.contracts.ContractBoardBlock;
    }
    private static boolean vaultLive(ServerPlayer p,Site s){
        return sameLevel(p,s)&&p.level().hasChunkAt(s.pos())&&p.level().getBlockState(s.pos()).is(BanksHeists.VAULT.get());
    }
    private static boolean treasuryFormed(ServerPlayer p,Site site){
        if(!sameLevel(p,site))return false;
        BlockState door=p.level().getBlockState(site.pos());
        if(!door.is(BanksHeists.TREASURY.get()))return false;
        Direction in=door.getValue(Station.FACING).getOpposite(),right=in.getClockWise();
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=0;z<3;z++){
            if(x==0&&y==0&&z==0)continue;
            BlockPos pos=site.pos().relative(right,x).above(y).relative(in,z);
            if(!p.level().hasChunkAt(pos))return false;
            BlockState b=p.level().getBlockState(pos);
            if(x==0&&y==0&&z==2){
                if(!b.is(BanksHeists.CORE.get()))return false;
            }else if(!b.is(BanksHeists.WALL.get()))return false;
        }
        return true;
    }

    static void create(ServerPlayer p,BlockPos pos){
        var d=HeistData.get(p.getServer());Site key=Site.at(p,pos);
        Vault existing=d.vaults.get(key);
        if(existing==null){d.vaults.put(key,new Vault(p.getUUID()));d.setDirty();}
    }
    static void open(ServerPlayer p,BlockPos pos,Kind kind){
        Site site=Site.at(p,pos);
        if(!eligible(p)||!near(p,site,6))return;
        try{
            var d=HeistData.get(p.getServer());
            var r=runtime(p);
            switch(kind){
                case VAULT -> {
                    Vault v=d.vaults.get(site);
                    if(v==null)throw fail("A player must place this vault to claim it.");
                    if(v.permissions(p.getUUID())>0){
                        openVault(p,d,site,v);
                        start(p,new Session(p,pos,"vault"));
                    }else begin(p,pos,false);
                }
                case COUNTER -> start(p,new Session(p,pos,"counter"));
                case TREASURY -> {
                    requireTreasury();
                    if(!treasuryFormed(p,site))throw fail("Incomplete 3 × 3 × 3 Treasury. Fit a core at the back center.");
                    if(Integrations.TreasuryAccess.manager(p)&&!p.isShiftKeyDown())start(p,new Session(p,pos,"treasury"));
                    else begin(p,pos,true);
                }
                case INTAKE -> {
                    if(!Integrations.loaded("lawsjustice")||!Integrations.PrisonAccess.available(p,pos))
                        throw fail("Place this desk inside a configured Laws & Justice prison.");
                    start(p,new Session(p,pos,"intake"));
                }
            }
        }catch(IllegalStateException|IllegalArgumentException ex){warn(p,safeMessage(ex));}
    }
    private static void openVault(ServerPlayer p,HeistData d,Site site,Vault v){
        if(v.owner.equals(p.getUUID())){
            runtime(p).attempts.entrySet().removeIf(entry->{
                if(!entry.getValue().site.equals(site))return false;
                ServerPlayer thief=p.getServer().getPlayerList().getPlayer(entry.getKey());
                if(thief!=null){
                    removeBag(thief,entry.getValue().bag);extraction(thief,false);
                    runtime(p).sessions.remove(thief.getUUID());close(thief);
                    warn(thief,"The owner opened the vault.");
                }
                return true;
            });
            for(Case c:d.cases.values()){
                if(c.site.equals(site)&&c.status==Status.HIDDEN){
                    c.status=Status.ACTIVE;
                    ServerPlayer suspect=p.getServer().getPlayerList().getPlayer(c.thief);
                    if(suspect!=null){position(c,suspect);wanted(suspect);}
                    warn(p,"Vault theft discovered. A bounty is available in Contracts & Bounties.");
                    d.setDirty();
                }
            }
        }
        animate(p,site);
    }
    private static void animate(ServerPlayer p,Site site){
        BlockState state=p.level().getBlockState(site.pos());
        if(state.hasProperty(Station.OPEN)){
            p.level().setBlock(site.pos(),state.setValue(Station.OPEN,true),3);
            p.level().scheduleTick(site.pos(),state.getBlock(),8*CLOCK);
        }
    }
    private static void requireTreasury(){
        if(!Integrations.loaded("kingdomtreasury"))throw fail("Crown Ledger is required for public funds.");
    }
    private static void begin(ServerPlayer p,BlockPos pos,boolean treasury){
        Runtime r=runtime(p);var d=HeistData.get(p.getServer());Site site=Site.at(p,pos);
        if(r.attempts.containsKey(p.getUUID())||r.attempts.values().stream().anyMatch(a->a.site.equals(site)))
            throw fail("A heist is already in progress.");
        if(d.cases.values().stream().anyMatch(c->c.thief.equals(p.getUUID())&&(c.active()||c.status==Status.HIDDEN)))
            throw fail("Your previous heist case is still open.");
        r.attempts.put(p.getUUID(),new Attempt(p,site,treasury));
        start(p,new Session(p,pos,"lock"));
    }
    private static void start(ServerPlayer p,Session s){
        runtime(p).sessions.put(p.getUUID(),s);
        send(p,s);
    }
    static void board(PlayerInteractEvent.RightClickBlock event){
        if(event.getHand()!=InteractionHand.MAIN_HAND||!event.getEntity().isShiftKeyDown()
            ||!isBoard(event.getLevel().getBlockState(event.getPos())))return;
        event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
        if(event.getEntity() instanceof ServerPlayer p&&eligible(p)&&near(p,Site.at(p,event.getPos()),6))
            start(p,new Session(p,event.getPos(),"board"));
    }
    static void cuff(PlayerInteractEvent.EntityInteract event){
        if(event.getHand()!=InteractionHand.MAIN_HAND||!event.getItemStack().is(BanksHeists.CUFFS.get()))return;
        if(!(event.getTarget() instanceof net.minecraft.world.entity.player.Player))return;
        event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
        if(!(event.getEntity() instanceof ServerPlayer hunter)||!(event.getTarget() instanceof ServerPlayer thief))return;
        Runtime r=runtime(hunter);
        if(hunter.distanceToSqr(thief)>16||hunter==thief||!eligible(hunter)||!eligible(thief)||thief.isCreative())return;
        if(!Integrations.loaded("lawsjustice")){warn(hunter,"Laws & Justice is required for custody.");return;}
        if(hunter.getUUID().equals(r.escorts.get(thief.getUUID()))){
            r.escorts.remove(thief.getUUID());warn(hunter,"Fugitive released.");return;
        }
        if(r.escorts.containsKey(thief.getUUID()))return;
        if(captureCase(hunter,thief)==null){warn(hunter,"Accept this fugitive's bounty first.");return;}
        r.escorts.put(thief.getUUID(),hunter.getUUID());
        warn(hunter,"Fugitive in custody. Lead them to the prison intake desk.");
        warn(thief,"You are in custody.");
    }
    private static Case captureCase(ServerPlayer hunter,ServerPlayer thief){
        return HeistData.get(hunter.getServer()).cases.values().stream()
            .filter(c->c.active()&&c.capturedBy.isEmpty()&&c.thief.equals(thief.getUUID())&&c.hunters.contains(hunter.getUUID())).findFirst().orElse(null);
    }
    private static boolean valid(ServerPlayer p,Session s){
        return eligible(p)&&near(p,s.anchor,6)&&p.getServer().getTickCount()<=s.expires&&p.level().hasChunkAt(s.anchor.pos())
            &&(p.level().getBlockState(s.anchor.pos()).getBlock() instanceof Station||isBoard(p.level().getBlockState(s.anchor.pos())));
    }
    static void action(ServerPlayer p,Net.Action a){
        Session s=runtime(p).sessions.get(p.getUUID());
        if(s==null||!s.id.equals(a.session()))return;
        if(a.verb().equals("close")){
            runtime(p).sessions.remove(p.getUUID());
            Attempt current=runtime(p).attempts.get(p.getUUID());
            if(current!=null&&!current.escaping)cancelAttempt(p,current,"You left the vault lock.");
            return;
        }
        if(!valid(p,s)){runtime(p).sessions.remove(p.getUUID());close(p);return;}
        int tick=p.getServer().getTickCount();
        if(s.lastTick!=tick){s.requests=0;s.lastTick=tick;}
        if(++s.requests>8)return;
        try{
            var d=HeistData.get(p.getServer());
            switch(s.screen){
                case "counter" -> {
                    if(a.verb().equals("next"))s.page++;
                    if(a.verb().equals("back"))s.page=Math.max(0,s.page-1);
                    if(a.verb().equals("select")){
                        Site key=s.vaults.get(a.index());Vault v=d.vaults.get(key);
                        if(v==null||v.permissions(p.getUUID())==0)throw fail("Vault access revoked.");
                        s.selected=key;s.screen="vault";
                    }
                }
                case "vault" -> vaultAction(p,d,s,a);
                case "vault_history" -> {
                    Vault v=d.vaults.get(s.selected);
                    if(v==null||!v.owner.equals(p.getUUID()))throw fail("Only the owner can view this log.");
                    if(a.verb().equals("return"))s.screen="vault";
                    if(a.verb().equals("next"))s.page++;
                    if(a.verb().equals("back"))s.page=Math.max(0,s.page-1);
                }
                case "lock","loot","treasury_loot" -> heistAction(p,d,s,a);
                case "treasury" -> {
                    if(!treasuryFormed(p,s.anchor))throw fail("The Treasury structure is incomplete.");
                    if(a.verb().equals("deposit")||a.verb().equals("withdraw")){
                        long value;
                        try{value=pt.cronicasrp.domain.Money.positive(a.text());}
                        catch(IllegalArgumentException ex){throw fail("Enter a positive euro amount with at most two decimal places.");}
                        Integrations.TreasuryAccess.move(p,value,a.verb().equals("deposit"));
                    }
                    if(a.verb().equals("history")){s.screen="treasury_history";s.page=0;}
                }
                case "treasury_history" -> {
                    if(!Integrations.TreasuryAccess.manager(p))throw fail("Only the President can view this log.");
                    if(a.verb().equals("return"))s.screen="treasury";
                    if(a.verb().equals("next"))s.page++;
                    if(a.verb().equals("back"))s.page=Math.max(0,s.page-1);
                }
                case "board","intake" -> boardAction(p,d,s,a);
                case "failed" -> {close(p);runtime(p).sessions.remove(p.getUUID());}
                default -> throw fail("This panel has closed.");
            }
            if(runtime(p).sessions.get(p.getUUID())==s)send(p,s);
        }catch(IllegalStateException|IllegalArgumentException ex){warn(p,safeMessage(ex));}
    }

    private static String safeMessage(RuntimeException ex){
        if(ex instanceof Rejected rejected)return rejected.getMessage();
        return switch(Objects.toString(ex.getMessage(),"")){
            case "gui.kingdomtreasury.wallet_full" -> "Your Realm Origins wallet cannot hold these funds.";
            case "gui.kingdomtreasury.insufficient_money" -> "Your Realm Origins wallet has insufficient funds.";
            default -> "That action could not be completed. Check access, funds and prison capacity.";
        };
    }
    private static void vaultAction(ServerPlayer p,HeistData d,Session s,Net.Action a){
        Vault v=d.vaults.get(s.selected);
        if(v==null||v.permissions(p.getUUID())==0)throw fail("Vault access revoked.");
        int slot=a.index(),rights=v.permissions(p.getUUID());
        boolean direct=s.anchor.equals(s.selected)&&vaultLive(p,s.selected);
        switch(a.verb()){
            case "back" -> {if(!direct){s.screen="counter";s.page=0;}}
            case "history" -> {
                if(!v.owner.equals(p.getUUID()))throw fail("Only the owner can view this log.");
                s.screen="vault_history";s.page=0;
            }
            case "rename","grant","priority" -> {
                if(!v.owner.equals(p.getUUID()))throw fail("Only the owner can manage this vault.");
                if(a.verb().equals("rename")){
                    String name=a.text().strip().replaceAll("[\\p{Cntrl}§]","");
                    if(name.isBlank()||name.length()>28)throw fail("Enter a vault name of 1–28 characters.");
                    v.name=name;
                }else if(a.verb().equals("grant")){
                    var profile=p.getServer().getProfileCache().get(a.text().trim()).orElse(null);
                    if(profile==null||profile.getId().equals(p.getUUID()))throw fail("Enter a known Minecraft player name.");
                    if(a.count()<0||a.count()>3)throw fail("Choose valid permissions.");
                    if(a.count()==0)v.access.remove(profile.getId());else v.access.put(profile.getId(),a.count());
                }else{
                    requireSlot(slot,SLOTS);
                    int next=switch(v.priorities[slot]){case 0->1;case 1->3;default->0;};
                    int spent=d.vaults.values().stream().filter(o->o.owner.equals(p.getUUID()))
                        .mapToInt(o->Arrays.stream(o.priorities).sum()).sum();
                    if(spent-v.priorities[slot]+next>6){next=0;if(v.priorities[slot]==0)throw fail("You have no priority points left.");}
                    v.priorities[slot]=next;
                }
            }
            case "deposit","withdraw","recovered" -> {
                if(!direct)throw fail("Visit the physical vault to move items.");
                if(a.verb().equals("recovered")){
                    if(!v.owner.equals(p.getUUID())||v.recovered.isEmpty())return;
                    ItemStack stack=v.recovered.getFirst();p.getInventory().add(stack);
                    if(stack.isEmpty())v.recovered.removeFirst();
                }else if(a.verb().equals("deposit")){
                    if((rights&1)==0)throw fail("You cannot deposit in this vault.");
                    requireSlot(slot,36);
                    ItemStack stack=p.getInventory().getItem(slot);
                    if(BanksHeists.bagId(stack)!=null&&runtime(p).attempts.containsKey(p.getUUID()))
                        throw fail("Finish extracting before storing a sealed loot bag.");
                    deposit(stack,v.items,a.count()==1?1:stack.getCount());
                    p.getInventory().setChanged();
                }else{
                    if((rights&2)==0)throw fail("You cannot withdraw from this vault.");
                    requireSlot(slot,SLOTS);ItemStack stack=v.items[slot];
                    ItemStack moved=stack.copyWithCount(a.count()==1?Math.min(1,stack.getCount()):stack.getCount());
                    int size=moved.getCount();
                    p.getInventory().add(moved);stack.shrink(size-moved.getCount());
                }
            }
            default -> {return;}
        }
        d.setDirty();
    }
    private static void requireSlot(int i,int length){if(i<0||i>=length)throw fail("Invalid inventory slot.");}
    private static void deposit(ItemStack source,ItemStack[] slots,int count){
        for(int pass=0;pass<2&&count>0;pass++)for(int i=0;i<slots.length&&count>0;i++){
            ItemStack target=slots[i];
            if(pass==0&&(target.isEmpty()||!ItemStack.isSameItemSameComponents(source,target)))continue;
            if(pass==1&&!target.isEmpty())continue;
            int give=Math.min(count,source.getMaxStackSize()-target.getCount());
            if(give<=0)continue;
            if(target.isEmpty())slots[i]=source.copyWithCount(give);else target.grow(give);
            source.shrink(give);count-=give;
        }
    }

    private static void heistAction(ServerPlayer p,HeistData d,Session s,Net.Action a){
        Attempt attempt=runtime(p).attempts.get(p.getUUID());
        if(attempt==null||!attempt.site.equals(s.anchor)||attempt.escaping)throw fail("The heist has ended.");
        if(s.screen.equals("lock")&&a.verb().equals("align")){
            requireSlot(a.index(),9);
            if(a.index()!=attempt.target){
                if(++attempt.misses==3){cancelAttempt(p,attempt,"The vault locked again. All items are still inside.");return;}
                attempt.nextTarget(p);
            }else if(++attempt.aligned==3){
                s.screen=attempt.treasury?"treasury_loot":"loot";
                attempt.deadline=p.getServer().getTickCount()+60*CLOCK;
                animate(p,attempt.site);
            }else attempt.nextTarget(p);
        }else if(s.screen.equals("loot")&&a.verb().equals("pick")){
            requireSlot(a.index(),SLOTS);
            Vault v=d.vaults.get(attempt.site);
            if(v==null)throw fail("Vault is gone.");
            ItemStack stack=v.items[a.index()];
            if(stack.isEmpty()||stack.is(BanksHeists.BAG.get()))return;
            Loot chosen=attempt.selection.get(a.index());
            int old=chosen==null?0:chosen.stack().getCount();
            int amount=a.count()==1?(old+1)%(stack.getCount()+1):old>0?0:stack.getCount();
            if(amount==0)attempt.selection.remove(a.index());
            else attempt.selection.put(a.index(),new Loot(a.index(),stack.copyWithCount(amount)));
        }else if(!s.screen.equals("lock")&&a.verb().equals("seal")){
            if(!attempt.treasury&&attempt.selection.isEmpty())throw fail("Choose something to take first.");
            if(p.getInventory().getFreeSlot()<0)throw fail("Make room in your inventory for the sealed bag.");
            if(attempt.treasury&&Integrations.TreasuryAccess.available(p.getServer(),"CHRONICLES")<5)
                throw fail("There are no uncommitted funds to take.");
            p.getInventory().add(BanksHeists.bag(attempt.bag));
            attempt.escaping=true;
            runtime(p).sessions.remove(p.getUUID());close(p);
            extraction(p,true);
        }
    }

    private static void boardAction(ServerPlayer hunter,HeistData d,Session s,Net.Action a){
        if(a.verb().equals("next")){s.page++;return;}
        if(a.verb().equals("back")){s.page=Math.max(0,s.page-1);return;}
        Case c=d.cases.get(s.rows.get(a.index()));
        if(c==null||!c.active()||!c.capturedBy.isEmpty()||c.thief.equals(hunter.getUUID()))return;
        if(s.screen.equals("board")&&a.verb().equals("poster")){
            if(!isBoard(hunter.level().getBlockState(s.anchor.pos())))return;
            if(!hunter.getInventory().add(PosterEntity.print(c.id)))throw fail("Make room in your inventory for a poster.");
            if(c.portrait==null){
                var online=hunter.getServer().getPlayerList().getPlayer(c.thief);
                if(online!=null){
                    c.portrait=new net.minecraft.world.item.component.ResolvableProfile(online.getGameProfile());
                    d.setDirty();
                } else {
                    var server=hunter.getServer();
                    net.minecraft.world.level.block.entity.SkullBlockEntity.fetchGameProfile(c.thief).thenAcceptAsync(
                        profile->profile.ifPresent(value->{c.portrait=new net.minecraft.world.item.component.ResolvableProfile(value);d.setDirty();}),server);
                }
            }
            warn(hunter,"Wanted poster printed. Use it on a wall.");
            return;
        }
        if(s.screen.equals("board")&&a.verb().equals("accept")){
            c.hunters.add(hunter.getUUID());d.setDirty();return;
        }
        if(!s.screen.equals("intake")||!a.verb().equals("deliver")||!c.hunters.contains(hunter.getUUID()))return;
        ServerPlayer thief=hunter.getServer().getPlayerList().getPlayer(c.thief);
        if(thief==null||thief==hunter||!thief.isAlive()||!near(thief,s.anchor,5)
            ||!hunter.getUUID().equals(runtime(hunter).escorts.get(c.thief)))
            throw fail("The fugitive must be in your custody and next to the intake desk.");
        Integrations.PrisonAccess.handover(hunter,thief,s.anchor.pos(),c);
        c.capturedBy=Integrations.name(hunter);d.setDirty();
        runtime(hunter).escorts.remove(c.thief);
        boolean returned=tryReturn(hunter.getServer(),d,c);
        if(!returned){c.remaining=0;c.burned=true;d.setDirty();}
        long reward=0;
        if(Integrations.loaded("kingdomtreasury")){
            try{reward=Integrations.TreasuryAccess.reward(hunter,c.rewardLimit());}
            catch(IllegalStateException|IllegalArgumentException ex){warn(hunter,"The bounty payment is unavailable right now.");}
        }
        warn(hunter,reward>0?"Capture complete. Bounty paid to your Realm Origins wallet: "+money(reward)+".":"Capture complete. No public funds were available for the bounty.");
        warn(thief,"Loot seized. Your wanted level was cleared.");
        wanted(thief);
    }

    private static boolean tryReturn(MinecraftServer server,HeistData d,Case c){
        if(c.status==Status.RETURNED||c.status==Status.CLAIMED)return true;
        try{
            if(c.amount>0){requireTreasury();Integrations.TreasuryAccess.refund(server,c);}
            else {
                Vault vault=d.vaults.get(c.site);
                if(vault==null)throw fail("Vault data missing.");
                vault.restore(c.loot);
            }
            c.status=Status.RETURNED;d.setDirty();return true;
        }catch(IllegalStateException|IllegalArgumentException error){return false;}
    }
    private static void position(Case c,ServerPlayer p){
        if(c.initial>=4&&c.clue==null)c.clue=Site.at(p,p.blockPosition());
    }
    private static boolean hasBag(ServerPlayer p,UUID bag){
        return p.getInventory().contains(s->bag.equals(BanksHeists.bagId(s)));
    }
    private static void removeBag(ServerPlayer p,UUID bag){
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            ItemStack stack=p.getInventory().getItem(i);
            if(bag.equals(BanksHeists.bagId(stack)))p.getInventory().setItem(i,ItemStack.EMPTY);
        }
    }
    private static void cancelAttempt(ServerPlayer p,Attempt a,String message){
        runtime(p).attempts.remove(p.getUUID());removeBag(p,a.bag);extraction(p,false);warn(p,message);
        var s=runtime(p).sessions.get(p.getUUID());
        if(s!=null&&List.of("lock","loot","treasury_loot").contains(s.screen)){
            s.screen="failed";send(p,s);
        }
    }
    private static void extract(ServerPlayer p,HeistData d,Attempt a,Vault vault){
        var r=runtime(p);long amount=0;
        List<Loot> loot=List.copyOf(a.selection.values());
        String currency="";
        int stars=5;
        if(a.treasury){
            currency=Integrations.TreasuryAccess.currency();
            amount=Integrations.TreasuryAccess.seize(p,currency);
            if(amount==0){cancelAttempt(p,a,"There were no funds available to take.");return;}
        }else{
            int points=0;
            for(Loot l:loot){
                ItemStack source=vault.items[l.slot()];
                if(!ItemStack.isSameItemSameComponents(source,l.stack())||source.getCount()<l.stack().getCount()){
                    cancelAttempt(p,a,"The vault inventory changed before extraction.");return;
                }
                points+=l.stack().getCount()*(1+vault.priorities[l.slot()]);
            }
            stars=points>=160?5:points>=80?4:points>=35?3:points>=12?2:1;
            for(Loot l:loot)vault.items[l.slot()].shrink(l.stack().getCount());
        }
        ItemStack armor=p.getItemBySlot(EquipmentSlot.CHEST);
        Case c=new Case(a.bag,p.getUUID(),a.site,loot,amount,now(),currency,Integrations.name(p),
            Integrations.race(p),armor.isEmpty()?"No chest armor":armor.getHoverName().getString(),
            stars,Math.max(1,(p.getServer().getTickCount()-a.start)/CLOCK));
        c.portrait=new net.minecraft.world.item.component.ResolvableProfile(p.getGameProfile());
        d.cases.put(c.id,c);d.setDirty();r.attempts.remove(p.getUUID());extraction(p,false);
        if(a.treasury){
            position(c,p);
            for(ServerPlayer player:p.getServer().getPlayerList().getPlayers()) {
                CompoundTag tag=new CompoundTag();tag.putString("event","alert");Net.send(player,tag);
            }
            wanted(p);
        }
    }
    private static void refreshBag(HeistData d, ItemStack stack){
        UUID bag=BanksHeists.bagId(stack);
        if(bag==null)return;
        Case c=d.cases.get(bag);
        if(c==null)return;
        String label=switch(c.status){
            case AVAILABLE->"Unlocked Loot Bag";
            case RETURNED->"Seized Loot Bag";
            case CLAIMED->"Empty Loot Bag";
            default->"Sealed Loot Bag";
        };
        var current=stack.get(net.minecraft.core.component.DataComponents.ITEM_NAME);
        if(current==null||!label.equals(current.getString())){
            stack.set(net.minecraft.core.component.DataComponents.ITEM_NAME,Component.literal(label));
            int icon=switch(c.status){case AVAILABLE->1;case RETURNED,CLAIMED->2;default->0;};
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA,new net.minecraft.world.item.component.CustomModelData(icon));
        }
    }
    static void destroyBag(MinecraftServer server,UUID id){
        if(id==null)return;
        HeistData d=HeistData.get(server);Case c=d.cases.get(id);
        if(c==null||c.status==Status.RETURNED||c.status==Status.CLAIMED)return;
        c.burned=true;d.setDirty();
        if(c.status==Status.AVAILABLE)tryReturn(server,d,c);
    }
    static void openBag(ServerPlayer p,ItemStack bag){
        UUID id=BanksHeists.bagId(bag);var d=HeistData.get(p.getServer());Case c=d.cases.get(id);
        if(c==null){
            boolean pending=runtime(p).attempts.values().stream().anyMatch(a->a.bag.equals(id));
            if(!pending)bag.shrink(1);else warn(p,"The loot bag is sealed.");
            return;
        }
        if(c.status==Status.RETURNED||c.status==Status.CLAIMED){warn(p,"This bag is empty.");bag.shrink(1);return;}
        if(!c.thief.equals(p.getUUID())){warn(p,"This loot bag is sealed to another player.");return;}
        if(c.status!=Status.AVAILABLE||c.burned){warn(p,"The loot bag is sealed.");return;}
        try{
            if(c.amount>0){requireTreasury();Integrations.TreasuryAccess.credit(p,c);}
            else for(Loot loot:c.loot){
                ItemStack moved=loot.stack().copy();
                p.getInventory().add(moved);
                if(!moved.isEmpty())p.drop(moved,false);
            }
            c.status=Status.CLAIMED;bag.shrink(1);d.setDirty();warn(p,"Loot bag opened.");
        }catch(IllegalStateException|IllegalArgumentException ex){warn(p,safeMessage(ex));}
    }

    static void tick(ServerTickEvent.Post event){
        MinecraftServer server=event.getServer();int tick=server.getTickCount();var r=runtime(server);var d=HeistData.get(server);
        for(ServerPlayer p:server.getPlayerList().getPlayers()){
            UUID id=p.getUUID();Attempt a=r.attempts.get(id);
            if(a!=null)tickAttempt(p,d,a,tick);
            Session s=r.sessions.get(id);
            if(s!=null&&!valid(p,s)){r.sessions.remove(id);close(p);}
            if(s!=null&&s.screen.equals("lock")&&tick%CLOCK==0&&r.sessions.get(id)==s)send(p,s);
            UUID escort=r.escorts.get(id);
            if(escort!=null)tickEscort(p,r,server.getPlayerList().getPlayer(escort));
        }
        if(tick%CLOCK!=0)return;
        for(Case c:d.cases.values()){
            ServerPlayer p=server.getPlayerList().getPlayer(c.thief);
            if(c.active()){
                if(c.burned&&c.remaining<=0){tryReturn(server,d,c);continue;}
                if(p==null)continue;
                position(c,p);
                if(tick>=r.combatUntil.getOrDefault(c.thief,0))c.remaining=Math.max(0,c.remaining-CLOCK);
                if(c.remaining==0){
                    if(c.burned)tryReturn(server,d,c);else c.status=Status.AVAILABLE;
                    warn(p,c.burned?"The case expired. Reserved loot returns to the vault.":"Manhunt ended. You can open the loot bag.");
                    r.escorts.remove(c.thief);
                }
                d.setDirty();
            }else if(c.burned&&c.status==Status.AVAILABLE)tryReturn(server,d,c);
        }
        for(ServerPlayer p:server.getPlayerList().getPlayers()){
            wanted(p);
            for(int i=0;i<p.getInventory().getContainerSize();i++)refreshBag(d,p.getInventory().getItem(i));
            for(int i=0;i<p.getEnderChestInventory().getContainerSize();i++)refreshBag(d,p.getEnderChestInventory().getItem(i));
        }
    }
    private static void tickAttempt(ServerPlayer p,HeistData d,Attempt a,int tick){
        Vault vault=d.vaults.get(a.site);
        try{
            if(!eligible(p)||!sameLevel(p,a.site)||(a.treasury?!treasuryFormed(p,a.site):vault==null||!vaultLive(p,a.site))){
                cancelAttempt(p,a,"The heist was interrupted.");return;
            }
            if(!a.escaping){
                if(tick>a.deadline||!near(p,a.site,6))cancelAttempt(p,a,"The attempt ended before extraction.");
            }else if(!hasBag(p,a.bag))cancelAttempt(p,a,"The sealed bag was lost before extraction.");
            else if(tick>a.deadline+3*60*CLOCK)cancelAttempt(p,a,"You ran out of time to extract.");
            else if(!near(p,a.site,a.treasury?PUBLIC_BOUNDARY:vault.boundary))extract(p,d,a,vault);
        }catch(IllegalArgumentException|IllegalStateException ex){cancelAttempt(p,a,safeMessage(ex));}
    }
    private static void tickEscort(ServerPlayer p,Runtime r,ServerPlayer hunter){
        if(hunter==null||!hunter.isAlive()||!p.isAlive()||p.level()!=hunter.level()||
            captureCase(hunter,p)==null||p.distanceToSqr(hunter)>144){
            r.escorts.remove(p.getUUID());return;
        }
        if(p.distanceToSqr(hunter)>9){
            Vec3 step=hunter.position().subtract(p.position()).normalize().scale(.12);
            p.setDeltaMovement(step.x,p.getDeltaMovement().y,step.z);p.hurtMarked=true;
        }
    }
    static void combat(LivingDamageEvent.Post event){
        if(!(event.getEntity() instanceof ServerPlayer victim)||
            !(event.getSource().getEntity() instanceof ServerPlayer attacker))return;
        if(captureCase(attacker,victim)!=null)runtime(victim).combatUntil.put(victim.getUUID(),victim.getServer().getTickCount()+30*CLOCK);
        if(captureCase(victim,attacker)!=null)runtime(attacker).combatUntil.put(attacker.getUUID(),attacker.getServer().getTickCount()+30*CLOCK);
    }
    static void death(LivingDeathEvent event){
        if(event.getEntity() instanceof ServerPlayer p){
            Attempt a=runtime(p).attempts.get(p.getUUID());
            if(a!=null)cancelAttempt(p,a,"You died before extracting.");
            runtime(p).escorts.remove(p.getUUID());
        }
    }
    static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(event.getEntity() instanceof ServerPlayer p){
            var d=HeistData.get(p.getServer());
            for(Case c:d.cases.values())if(c.active()&&c.thief.equals(p.getUUID())){
                position(c,p);d.setDirty();
            }
            wanted(p);
        }
    }
    static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p){
            var r=runtime(p);
            Attempt a=r.attempts.remove(p.getUUID());
            if(a!=null)removeBag(p,a.bag);
            r.sessions.remove(p.getUUID());r.escorts.remove(p.getUUID());r.combatUntil.remove(p.getUUID());
        }
    }
    private static void wanted(ServerPlayer p){
        var d=HeistData.get(p.getServer());var r=runtime(p);CompoundTag tag=new CompoundTag();
        tag.putString("event","wanted");
        ListTag nearby=new ListTag();
        for(Case c:d.cases.values()){
            if(c.stars()==0)continue;
            if(c.thief.equals(p.getUUID())){
                tag.putInt("stars",c.stars());tag.putInt("seconds",(c.remaining+CLOCK-1)/CLOCK);
                tag.putBoolean("combat",r.combatUntil.getOrDefault(c.thief,0)>p.getServer().getTickCount());
            }else{
                ServerPlayer target=p.getServer().getPlayerList().getPlayer(c.thief);
                if(target!=null&&target.level()==p.level()&&p.distanceToSqr(target)<=32*32&&p.hasLineOfSight(target)){
                    CompoundTag other=new CompoundTag();other.putUUID("player",c.thief);other.putInt("stars",c.stars());nearby.add(other);
                }
            }
        }
        tag.put("nearby",nearby);Net.send(p,tag);
    }
    static void commands(RegisterCommandsEvent e){
        e.getDispatcher().register(Commands.literal("banksheists").requires(s->s.hasPermission(2))
            .then(Commands.literal("boundary").then(Commands.argument("blocks",IntegerArgumentType.integer(8,96))
            .executes(ctx->{
                ServerPlayer p=ctx.getSource().getPlayerOrException();
                var hit=p.pick(6,0,false);
                if(!(hit instanceof net.minecraft.world.phys.BlockHitResult block))return 0;
                var d=HeistData.get(p.getServer());Vault v=d.vaults.get(Site.at(p,block.getBlockPos()));
                if(v==null){warn(p,"Look at a personal vault first.");return 0;}
                v.boundary=IntegerArgumentType.getInteger(ctx,"blocks");d.setDirty();
                warn(p,"Vault extraction boundary: "+v.boundary+" blocks.");return 1;
            }))));
    }
    private static void extraction(ServerPlayer p, boolean active){
        CompoundTag tag=new CompoundTag();tag.putString("event","extraction");tag.putBoolean("active",active);Net.send(p,tag);
    }
    private static void close(ServerPlayer p){CompoundTag t=new CompoundTag();t.putString("event","close");Net.send(p,t);}
    private static String money(long cents){
        return pt.cronicasrp.domain.Money.formatEnglish(cents);
    }
    private static String time(Case c){
        long seconds=Math.max(0,(now()-c.stolenAt)/1000);
        if(c.initial==1)return seconds<3600?"Less than an hour ago":"About "+seconds/3600+"h ago";
        if(c.initial==2){
            long low=seconds/1800*30;
            return elapsed(low)+" to "+elapsed(low+30)+" ago";
        }
        if(c.initial==3)return "About "+elapsed((seconds+150)/300*5)+" ago";
        if(c.initial==4)return elapsed(seconds/60)+" ago";
        return elapsed(seconds/60)+" "+seconds%60+"s ago";
    }
    private static String elapsed(long minutes){
        return minutes>=60?minutes/60+"h "+minutes%60+"m":minutes+"m";
    }
    private static String clues(Case c,boolean owner){
        if(!owner)return "";
        String first=c.amount>0?"Treasury loot bag":c.loot.getFirst().stack().getHoverName().getString();
        StringBuilder text=new StringBuilder(time(c)).append("\nFirst item stolen: ").append(first);
        if(c.initial>=2)text.append("\nHeist duration: ").append(c.duration).append("s");
        if(c.initial>=3)text.append("\nArmor at exit: ").append(c.armor);
        if(c.initial>=4){
            text.append("\nOrigin: ").append(c.race);
            text.append("\n").append(c.amount>0?"Escape: ":"Discovery: ");
            text.append(c.clue==null?"Awaiting the suspect's next login":
                c.clue.pos().toShortString()+" · "+c.clue.dimension());
        }
        if(c.initial==5)text.append("\nSuspect: ").append(c.name);
        return text.toString();
    }
    private static CompoundTag row(String title,String detail){
        var t=new CompoundTag();t.putString("title",title);t.putString("detail",detail);return t;
    }
    private static String starText(int count){return "★".repeat(count)+"☆".repeat(5-count);}
    private static int page(Session session,int size){
        session.page=Math.max(0,Math.min(session.page,Math.max(0,(size-1)/BOARD_LIMIT)));return session.page*BOARD_LIMIT;
    }

    private static void send(ServerPlayer p,Session s){
        CompoundTag t=new CompoundTag();t.putString("event","screen");t.putString("screen",s.screen);t.putUUID("session",s.id);
        HeistData d=HeistData.get(p.getServer());ListTag rows=new ListTag();
        var registry=p.registryAccess();
        switch(s.screen){
            case "counter" -> {
                List<Map.Entry<Site,Vault>> entries=d.vaults.entrySet().stream().filter(e->e.getValue().permissions(p.getUUID())>0).toList();
                int start=page(s,entries.size());s.vaults.clear();
                for(int i=start;i<Math.min(start+BOARD_LIMIT,entries.size());i++){
                    var e=entries.get(i);s.vaults.put(i-start,e.getKey());
                    Vault v=e.getValue();rows.add(row(v.name,v.owner.equals(p.getUUID())?"Owner":"Shared vault"));
                }
            }
            case "vault" -> {
                Vault v=d.vaults.get(s.selected);if(v==null||v.permissions(p.getUUID())==0){close(p);return;}
                boolean owner=v.owner.equals(p.getUUID());
                t.putString("title",v.name);t.putBoolean("owner",owner);
                t.putBoolean("direct",s.anchor.equals(s.selected)&&vaultLive(p,s.selected));
                t.putInt("rights",v.permissions(p.getUUID()));
                ItemStack[] shown=Arrays.stream(v.items).map(ItemStack::copy).toArray(ItemStack[]::new);
                for(ItemStack item:shown)refreshBag(d,item);
                t.put("items",HeistData.stacks(shown,registry));t.putIntArray("priority",v.priorities);
                if(owner){
                    t.putInt("spent",d.vaults.values().stream().filter(o->o.owner.equals(p.getUUID()))
                        .mapToInt(o->Arrays.stream(o.priorities).sum()).sum());
                    t.putInt("recovered",v.recovered.size());
                    ListTag marks=new ListTag();var all=new ArrayList<>(d.cases.values());Collections.reverse(all);
                    for(Case c:all){
                        if(!c.site.equals(s.selected)||c.status==Status.HIDDEN||marks.size()>=54)continue;
                        for(Loot l:c.loot){
                            CompoundTag mark=row(l.stack().getCount()+" × "+l.stack().getHoverName().getString(),
                                clues(c,true)+"\nStatus: "+status(c));
                            mark.putInt("slot",l.slot());marks.add(mark);
                        }
                    }
                    t.put("marks",marks);
                }
            }
            case "lock","loot","treasury_loot" -> {
                Attempt a=runtime(p).attempts.get(p.getUUID());if(a==null){close(p);return;}
                t.putInt("target",a.target);t.putInt("aligned",a.aligned);t.putInt("misses",a.misses);
                t.putInt("seconds",Math.max(0,(a.deadline-p.getServer().getTickCount()+19)/CLOCK));
                if(s.screen.equals("loot")){
                    Vault v=d.vaults.get(a.site);t.put("items",HeistData.stacks(v.items,registry));
                    int[] picked=new int[SLOTS];a.selection.forEach((i,l)->picked[i]=l.stack().getCount());
                    t.putIntArray("picked",picked);
                }
                if(s.screen.equals("treasury_loot")){
                    long available=Integrations.TreasuryAccess.available(p.getServer(),"CHRONICLES");
                    t.putString("amount",money(Math.min(240_000,available/5)));
                }
            }
            case "treasury" -> {
                if(!Integrations.TreasuryAccess.manager(p)){close(p);return;}
                String c="CHRONICLES";
                t.putString("amount",money(Integrations.TreasuryAccess.available(p.getServer(),c)));
                t.putString("committed",money(Integrations.TreasuryAccess.committed(p.getServer(),c)));
            }
            case "vault_history" -> {
                Vault v=d.vaults.get(s.selected);
                if(v==null||!v.owner.equals(p.getUUID())){close(p);return;}
                var cases=d.cases.values().stream().filter(c->c.site.equals(s.selected)&&c.status!=Status.HIDDEN)
                    .sorted(Comparator.comparingLong((Case c)->c.stolenAt).reversed()).toList();
                int start=page(s,cases.size());
                for(int i=start;i<Math.min(start+BOARD_LIMIT,cases.size());i++){
                    Case c=cases.get(i);
                    int items=c.loot.stream().mapToInt(l->l.stack().getCount()).sum();
                    rows.add(row(items+" items · "+status(c),starText(c.initial)+"\n"+clues(c,true)));
                }
            }
            case "treasury_history" -> {
                if(!Integrations.TreasuryAccess.manager(p)){close(p);return;}
                var cases=d.cases.values().stream().filter(c->c.amount>0).sorted(Comparator.comparingLong((Case c)->c.stolenAt).reversed()).toList();
                int start=page(s,cases.size());
                for(int i=start;i<Math.min(start+BOARD_LIMIT,cases.size());i++){
                    Case c=cases.get(i);rows.add(row(money(c.amount)+" · "+status(c),clues(c,true)));
                }
            }
            case "board","intake" -> {
                boolean intake=s.screen.equals("intake");
                var cases=d.cases.values().stream().filter(c->c.active()&&c.capturedBy.isEmpty()&&!c.thief.equals(p.getUUID())
                    &&(!intake||c.hunters.contains(p.getUUID()))).toList();
                int start=page(s,cases.size());s.rows.clear();
                for(int i=start;i<Math.min(start+BOARD_LIMIT,cases.size());i++){
                    Case c=cases.get(i);s.rows.put(i-start,c.id);
                    boolean accepted=c.hunters.contains(p.getUUID());
                    String title=(c.amount>0?"Public vault":"Personal vault")+" · "+(c.initial==5?c.name:"Unknown suspect");
                    CompoundTag entry=row(title,starText(c.stars())+" · "+time(c)+"\n"+clues(c,accepted));
                    entry.putBoolean("accepted",accepted);rows.add(entry);
                }
            }
            default -> {}
        }
        t.put("rows",rows);t.putInt("page",s.page);Net.send(p,t);
    }
    private static String status(Case c){
        return switch(c.status){
            case HIDDEN->"Undiscovered";case ACTIVE->c.burned?"Burned · return pending":"Sealed";
            case AVAILABLE->"Unlocked";case RETURNED->"Returned";case CLAIMED->"Claimed";
        };
    }
}
