package pt.banksheists;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import pt.crownledger.compat.WalletBridge;
import pt.crownledger.data.TreasuryData;
import pt.crownledger.domain.Treasury;
import pt.crownledger.service.CrownService;
import pt.cronicasrp.ModAttachments;
import pt.lawsjustice.data.JusticeData;
import pt.lawsjustice.domain.JusticeLedger;
import pt.lawsjustice.service.JusticeService;

final class Integrations {
    private Integrations() {}
    static boolean loaded(String id){return ModList.get().isLoaded(id);}
    static String name(ServerPlayer p){
        if(loaded("cronicasrp")){
            var profile=p.getData(ModAttachments.PROFILE);
            if(profile.created()&&!profile.name().isBlank())return profile.name();
        }
        return p.getGameProfile().getName();
    }
    static String race(ServerPlayer p){
        if(loaded("cronicasrp")){
            var profile=p.getData(ModAttachments.PROFILE);
            if(profile.created()&&!profile.race().isBlank())return profile.race();
        }
        return "Unknown";
    }
    static boolean restrained(ServerPlayer p){
        return loaded("lawsjustice")&&(JusticeService.imprisoned(p)||pt.lawsjustice.service.CourtService.restricted(p));
    }

    static final class TreasuryAccess {
        private TreasuryAccess() {}
        static String currency(){return Treasury.Currency.CHRONICLES.name();}
        static boolean manager(ServerPlayer p){return CrownService.mayManage(p);}
        static long balance(MinecraftServer server,String currency){
            return data(server).treasury.balance(Treasury.Currency.valueOf(currency));
        }
        static long committed(MinecraftServer server,String currency){
            var t=data(server).treasury;
            var kind=Treasury.Currency.valueOf(currency);
            var pending=t.pendingBatch();
            long reserved=pending!=null&&pending.currency()==kind?pending.totalNet():0;
            return Math.min(t.balance(kind),reserved);
        }
        static long available(MinecraftServer server,String currency){
            return balance(server,currency)-committed(server,currency);
        }
        private static TreasuryData data(MinecraftServer s){
            return TreasuryData.get(s);
        }
        static void move(ServerPlayer p,long amount,boolean deposit){
            if(!manager(p)||amount<=0)throw Game.fail("Only the President can move public funds.");
            var d=data(p.getServer());var c=Treasury.Currency.CHRONICLES;
            var next=d.treasury.copy();
            if(deposit){
                next.addFunds(c,amount,Treasury.Kind.DEPOSIT,p.getUUID(),"Bank vault deposit",System.currentTimeMillis());
                WalletBridge.debit(p,c,amount);
            }else{
                if(amount>available(p.getServer(),c.name()))throw Game.fail("Insufficient uncommitted funds.");
                next.removeFunds(c,amount,Treasury.Kind.CONTRACT_FUNDING,p.getUUID(),"Bank vault withdrawal",System.currentTimeMillis());
                WalletBridge.credit(p,c,amount);
            }
            d.treasury=next;d.setDirty();
        }
        static long seize(ServerPlayer p,String currency){
            var d=data(p.getServer());var c=Treasury.Currency.valueOf(currency);
            long available=available(p.getServer(),currency);
            long cap=240_000;
            long amount=Math.min(cap,available/5);
            if(amount<1)return 0;
            var next=d.treasury.copy();
            next.removeFunds(c,amount,Treasury.Kind.CONTRACT_FUNDING,p.getUUID(),"Treasury heist escrow",System.currentTimeMillis());
            d.treasury=next;d.setDirty();
            return amount;
        }
        static void refund(MinecraftServer s,HeistData.Case c){
            var d=data(s);var next=d.treasury.copy();
            next.addFunds(Treasury.Currency.valueOf(c.currency),c.amount,Treasury.Kind.CONTRACT_RETURN,
                c.thief,"Treasury heist returned",System.currentTimeMillis());
            d.treasury=next;d.setDirty();
        }
        static long reward(ServerPlayer player,long limit){
            var server=player.getServer();var d=data(server);var c=Treasury.Currency.CHRONICLES;
            long amount=Math.min(limit,Math.min(available(server,c.name()),WalletBridge.capacity(player,c)));
            if(amount<=0)return 0;
            var next=d.treasury.copy();
            next.removeFunds(c,amount,Treasury.Kind.CONTRACT_FUNDING,player.getUUID(),"Heist bounty",System.currentTimeMillis());
            WalletBridge.credit(player,c,amount);
            d.treasury=next;d.setDirty();
            return amount;
        }
        static void credit(ServerPlayer p,HeistData.Case c){
            WalletBridge.credit(p,Treasury.Currency.valueOf(c.currency),c.amount);
        }
    }

    static final class PrisonAccess {
        private PrisonAccess() {}
        static boolean available(ServerPlayer hunter,BlockPos desk){
            return JusticeService.protectedArea(hunter.serverLevel(),desk);
        }
        static void handover(ServerPlayer hunter,ServerPlayer target,BlockPos desk,HeistData.Case c){
            var server=hunter.getServer();var data=JusticeData.get(server);var ledger=data.ledger();
            if(JusticeService.imprisoned(target))throw Game.fail("This player is already imprisoned.");
            String dim=hunter.level().dimension().location().toString();
            var point=new JusticeLedger.Point(desk.getX(),desk.getY(),desk.getZ());
            var prison=ledger.prisons().values().stream()
                .filter(p->p.area().dimension().equals(dim)&&p.area().contains(point)).findFirst()
                .orElseThrow(()->Game.fail("Place this desk inside a configured Laws & Justice prison."));
            var cell=prison.cells().stream().filter(candidate->ledger.active().values().stream()
                .filter(s->s.cell().equals(candidate.id())).count()<candidate.capacity()).findFirst()
                .orElseThrow(()->Game.fail("No prison cell is available."));
            JusticeService.validateCell(server,prison,cell,target);
            var sentence=new JusticeLedger.Sentence(c.id,target.getUUID(),Integrations.name(target),prison.id(),cell.id(),
                hunter.getUUID(),Integrations.name(hunter),"Vault theft",System.currentTimeMillis(),1200L*c.initial,0,0,0);
            data.replace(ledger.sentence(sentence));
            JusticeService.transferToCell(target);
        }
    }
}
