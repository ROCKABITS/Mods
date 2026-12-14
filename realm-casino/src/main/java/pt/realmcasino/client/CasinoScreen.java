package pt.realmcasino.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import pt.realmcasino.network.CasinoNetwork;

/** Physical casino menu. Every outcome, balance and payment comes from an authoritative S2C snapshot. */
public final class CasinoScreen extends Screen {
    private enum Tab { PLAY, RULES, OWNER }
    private record BodyWidget(AbstractWidget widget,int y) {}
    private static final String[] SYMBOLS={"crown","ruby","sapphire","emerald","bell","moon","horseshoe","cherry"};
    private static final int[] TRIPLES={100,80,50,32,24,16,12,6};
    private static final int[] WHEEL={0,32,15,19,4,21,2,25,17,34,6,27,13,36,11,30,8,23,10,5,24,16,33,1,20,14,31,9,22,18,29,7,28,12,35,3,26};
    private static final net.minecraft.resources.ResourceLocation CLOTH = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("realmcasino","textures/gui/roulette_cloth.png");
    private static final net.minecraft.resources.ResourceLocation ROTOR = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("realmcasino","textures/gui/roulette_rotor.png");
    private final int[] layout = new int[pt.realmcasino.domain.Roulette.SPOTS];
    private int chip = 100;
    private boolean wheelView;
    private long bettingDeadline;
    private String chipQuantity = "100";
    private EditBox chipInput;
    private JsonObject data;
    private BiConsumer<String,JsonObject> requestSender=CasinoNetwork::request;
    private Tab tab=Tab.PLAY;
    private final List<Consumer<GuiGraphics>> paintings=new ArrayList<>();
    private final List<BodyWidget> bodyWidgets=new ArrayList<>();
    private EditBox stakeInput,amountInput,nameInput,minInput,maxInput,raiseInput;
    private String raiseDraft="1.00",coinSide="heads";
    private String stakeDraft="",amountDraft="100.00",nameDraft="",minDraft="",maxDraft="",notice="",animatedRound="";
    private int selectedNumber=17,px,py,pw,ph,bodyTop,bodyBottom,scroll,contentHeight,ticks,waitTicks,reelSounds;
    private long animatedRevision=-1,animationStart;
    private boolean waiting,error,completionSound;
    private boolean lastActive;
    private int animationFromStep;

    private CasinoScreen(JsonObject snapshot) {
        super(Component.translatable("gui.realmcasino.title"));data=snapshot;
        stakeDraft=decimal(Math.max(1,num(data,"minBet")));nameDraft=str(data,"name");minDraft=decimal(num(data,"minBet"));maxDraft=decimal(num(data,"maxBet"));
        if(shared()&&str(table(),"phase").equals("waiting"))stakeDraft=decimal(num(table(),"stake"));if(game().equals("horses"))selectedNumber=0;readNotice();beginAnimation(false);
    }
    public static void receive(String json) {
        if(json==null||json.length()>65536)return;final JsonObject snapshot;
        try {snapshot=JsonParser.parseString(json).getAsJsonObject();}catch(RuntimeException malformed){return;}
        var mc=Minecraft.getInstance();mc.execute(()->{
            if(flag(snapshot,"closed")){if(mc.screen instanceof CasinoScreen)mc.setScreen(null);if(mc.player!=null&&!str(snapshot,"error").isEmpty())mc.player.displayClientMessage(Component.translatable(str(snapshot,"error")),false);return;}
            if(mc.player==null||mc.level==null)return;
            if(mc.screen instanceof CasinoScreen current&&str(current.data,"machineId").equals(str(snapshot,"machineId")))current.accept(snapshot);
            else mc.setScreen(new CasinoScreen(snapshot));
        });
    }
    private void accept(JsonObject snapshot) {
        remember();
        if (game().equals("roulette") && !str(houseRound(),"id").equals(str(snapshot.has("round") && snapshot.get("round").isJsonObject() ? snapshot.getAsJsonObject("round") : new JsonObject(),"id"))) {
            java.util.Arrays.fill(layout,0);
            wheelView = true;
            bettingDeadline = 0;
        }
        if(flag(snapshot,"shared")&&snapshot.has("table")&&snapshot.get("table").isJsonObject()){var incoming=snapshot.getAsJsonObject("table");if(!game().equals("poker")&&str(incoming,"phase").equals("waiting")&&!flag(incoming,"seated"))stakeDraft=decimal(num(incoming,"stake"));}animationFromStep=str(round(),"id").equals(str(snapshot.has("round")&&snapshot.get("round").isJsonObject()?snapshot.getAsJsonObject("round"):new JsonObject(),"id"))?(int)num(round(),"steps"):0;data=snapshot;waiting=false;waitTicks=0;readNotice();beginAnimation(true);
        if(!flag(data,"owner"))tab=tab==Tab.OWNER?Tab.PLAY:tab;
        if("gui.realmcasino.configured".equals(str(data,"message"))){nameDraft=str(data,"name");minDraft=decimal(num(data,"minBet"));maxDraft=decimal(num(data,"maxBet"));}
        rebuild();
    }
    private void readNotice(){notice=str(data,"error");error=!notice.isBlank();if(!error)notice=str(data,"message");}
    private static String str(JsonObject o,String k){try{return o.has(k)&&!o.get(k).isJsonNull()?o.get(k).getAsString():"";}catch(RuntimeException e){return "";}}
    private static long num(JsonObject o,String k){try{return o.has(k)?o.get(k).getAsLong():0;}catch(RuntimeException e){return 0;}}
    private static boolean flag(JsonObject o,String k){try{return o.has(k)&&o.get(k).getAsBoolean();}catch(RuntimeException e){return false;}}
    private static JsonArray array(JsonObject o,String k){return o.has(k)&&o.get(k).isJsonArray()?o.getAsJsonArray(k):new JsonArray();}
    private JsonObject houseRound(){return data.has("round")&&data.get("round").isJsonObject()?data.getAsJsonObject("round"):new JsonObject();}
    private boolean shared(){return flag(data,"shared");}
    private JsonObject table(){return data.has("table")&&data.get("table").isJsonObject()?data.getAsJsonObject("table"):new JsonObject();}
    private JsonObject round(){
        if(!shared())return houseRound();JsonObject t=table();if(t.size()==0)return new JsonObject();JsonObject r=t.deepCopy();r.addProperty("startedAt",num(data,"serverNow"));r.addProperty("phase",str(t,"phase").equals("playing")?"active":str(t,"phase"));long payout=0;for(var v:array(t,"seats")){var seat=v.getAsJsonObject();if(flag(seat,"you")){payout=num(seat,"payout");r.addProperty("stake",num(seat,"buyin"));}}r.addProperty("payout",payout);return r;
    }
    private String game(){return str(data,"game");}
    private boolean activeHand(){return "active".equals(str(round(),"phase"));}
    private static Component tr(String key,Object...args){return Component.translatable("gui.realmcasino."+key,args);}
    public static String decimal(long cents){return BigDecimal.valueOf(cents,2).setScale(2).toPlainString();}
    private static Component money(long cents){return tr("money_format",decimal(cents));}
    private static long parseAmount(String text){return new BigDecimal(text.strip().replace(',','.')).setScale(2,RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();}
    private static long now(){return System.nanoTime()/1_000_000;}
    private void beginAnimation(boolean received) {
        JsonObject r=round();String id=str(r,"id");long revision=num(r,"revision");
        if(id.isBlank()||id.equals(animatedRound)&&revision==animatedRevision)return;
        boolean recent=num(data,"serverNow")-num(r,"startedAt")<10_000;
        animatedRound=id;animatedRevision=revision;lastActive=activeHand();reelSounds=0;completionSound=false;
        animationStart=(received||recent)&&CasinoPreferences.get().motion?now():now()-10_000;
        if(received)sound(0);
    }
    private long duration(){return switch(game()){case "slots"->2600;case "slots_five"->3400;case "horses"->5500;case "dice"->2100;case "coin"->2600;case "roulette","wheel"->3200;case "plinko"->3000;case "chicken"->650;default->850;};}
    private double progress(){return Math.clamp((now()-animationStart)/(double)duration(),0,1);}
    private boolean animating(){return (!shared()||str(table(),"phase").equals("finished"))&&!str(round(),"id").isBlank()&&progress()<1;}
    private void sound(int kind){if(!CasinoPreferences.get().sound)return;var event=kind==3?SoundEvents.CHICKEN_AMBIENT:kind==4?SoundEvents.NOTE_BLOCK_BASS.value():kind==2?SoundEvents.EXPERIENCE_ORB_PICKUP:kind==1?SoundEvents.NOTE_BLOCK_HAT.value():SoundEvents.UI_BUTTON_CLICK.value();Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event,kind==2?1.25f:kind==1?0.8f:0.85f,kind==2?0.13f:0.09f));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mouseX,int mouseY,float partial){}
    @Override public void tick(){
        ticks++;if(waiting&&++waitTicks>200){remember();waiting=false;notice="gui.realmcasino.connection_wait";error=true;rebuild();}
        if(!str(round(),"id").isBlank()){
            double p=progress();if(game().equals("slots")||game().equals("slots_five")){int stops=0;if(game().equals("slots_five")){for(int i=0;i<5;i++)if(p>=.55+i*.1125)stops++;}else stops=(p>=.68?1:0)+(p>=.84?1:0)+(p>=1?1:0);while(reelSounds<stops){sound(1);reelSounds++;}}
            if(CasinoPreferences.get().motion&&p<1&&java.util.List.of("horses","dice","coin").contains(game())){int contacts=(int)(p*(game().equals("horses")?20:game().equals("dice")?14:10));if(contacts>reelSounds){sound(1);reelSounds=contacts;}}
            if(CasinoPreferences.get().motion&&p<1&&(game().equals("plinko")||game().equals("wheel"))){int contacts=game().equals("plinko")?Math.min(12,(int)(p*13)):(int)(80*(1-Math.pow(1-p,4)));if(contacts>reelSounds){sound(1);reelSounds=contacts;}}
            if(p>=1&&!completionSound){remember();completionSound=true;if(game().equals("chicken")&&num(round(),"steps")>animationFromStep)sound(flag(round(),"crashed")?4:3);if(!activeHand()&&num(round(),"payout")>num(round(),"stake"))sound(2);rebuild();}
        }
        // Refresh also detects a timeout, another user's busy hand, or a dismantled physical machine.
        if(ticks%120==0&&!waiting&&!animating()&&bodyWidgets.stream().noneMatch(e->e.widget() instanceof EditBox box&&box.isFocused()))request("refresh",new JsonObject());
        if (bettingDeadline != 0 && tab == Tab.PLAY && !waiting && now() >= bettingDeadline) {
            bettingDeadline = 0;
            if (canSpinChips()) spinChips();
        }
        super.tick();
    }
    private boolean wide(){return pw>=600;}
    private boolean compact(){return ph<300;}
    @Override protected void init(){
        paintings.clear();bodyWidgets.clear();chipInput=null;stakeInput=null;amountInput=null;nameInput=null;minInput=null;maxInput=null;raiseInput=null;
        pw=Math.min(780,width-12);ph=Math.min(430,height-12);px=(width-pw)/2;py=(height-ph)/2;
        int tabsY=py+(compact()?34:51);bodyTop=tabsY+27;bodyBottom=py+ph-(compact()?34:41);
        int count=flag(data,"owner")?3:2,tw=Math.min(142,(pw-36-(count-1)*5)/count);
        for(int i=0;i<count;i++){Tab value=Tab.values()[i];button(px+17+i*(tw+5),tabsY,tw,20,tr(value.name().toLowerCase(Locale.ROOT)),()->{remember();bettingDeadline=0;tab=value;scroll=0;rebuild();},value==tab,false);}
        int x=px+17,w=pw-34,y=bodyTop;
        if(tab==Tab.PLAY){
            if(game().equals("roulette")){int end=roulettePanel(x,y,w);contentHeight=summary(x,end+10,w)-y;}
            else if(wide()){int side=230,gw=w-side-12;int a=gamePanel(x,y,gw),b=summary(x+gw+12,y,side);contentHeight=Math.max(a,b)-y;}
            else {int end=gamePanel(x,y,w);contentHeight=summary(x,end+10,w)-y;}
        }else if(tab==Tab.RULES)contentHeight=rules(x,y,w)-y;
        else contentHeight=owner(x,y,w)-y;
        int comfortX=px+pw-(compact()?90:204),comfortY=py+14;
        var soundButton=button(comfortX,comfortY,compact()?33:86,17,compact()?Component.literal(CasinoPreferences.get().sound?"♫":"×♫"):tr(CasinoPreferences.get().sound?"sound_on":"sound_off"),()->{remember();CasinoPreferences.get().sound=!CasinoPreferences.get().sound;CasinoPreferences.get().save();rebuild();},false,false);
        soundButton.setTooltip(Tooltip.create(tr(CasinoPreferences.get().sound?"sound_on":"sound_off")));
        var motionButton=button(comfortX+(compact()?37:92),comfortY,compact()?33:91,17,compact()?Component.literal(CasinoPreferences.get().motion?"»":"−"):tr(CasinoPreferences.get().motion?"motion_on":"motion_off"),()->{remember();CasinoPreferences.get().motion=!CasinoPreferences.get().motion;CasinoPreferences.get().save();if(!CasinoPreferences.get().motion)animationStart=now()-10_000;rebuild();},false,false);
        motionButton.setTooltip(Tooltip.create(tr(CasinoPreferences.get().motion?"motion_on":"motion_off")));
        scroll=Math.clamp(scroll,0,maximumScroll());positionWidgets();
        button(px+pw-92,py+ph-27,75,18,tr("close"),this::onClose,false,false);
    }
    private void remember(){if(chipInput!=null)chipQuantity=chipInput.getValue();if(stakeInput!=null)stakeDraft=stakeInput.getValue();if(amountInput!=null)amountDraft=amountInput.getValue();if(nameInput!=null)nameDraft=nameInput.getValue();if(minInput!=null)minDraft=minInput.getValue();if(maxInput!=null)maxDraft=maxInput.getValue();if(raiseInput!=null)raiseDraft=raiseInput.getValue();}
    private void rebuild(){clearWidgets();init();}
    private int gamePanel(int x,int y,int w){
        if(shared())return tablePanel(x,y,w);
        int h=switch(game()){case "plinko"->270;case "wheel"->266;case "chicken"->242;case "roulette"->249;case "blackjack"->238;case "horses"->260;default->225;};
        final int top=y;paintings.add(g->{CasinoTheme.felt(g,x,top,w,h);if(game().equals("slots")||game().equals("slots_five"))drawSlots(g,x,top,w,h);else if(game().equals("blackjack"))drawBlackjack(g,x,top,w,h);else drawArcade(g,x,top,w,h);});
        y+=h+8;
        if(game().equals("horses")){int cell=(w-12)/4;for(int i=0;i<4;i++){final int horse=i;bodyButton(x+i*(cell+4),y,cell,21,tr("horse_number",i+1),()->{remember();selectedNumber=horse;rebuild();},selectedNumber==i);}y+=29;}
        if(activeHand()&&game().equals("blackjack")){
            label(tr("your_turn"),x+4,y,w-8,CasinoTheme.LIGHT,true);y+=17;
            var hit=bodyButton(x,y,(w-5)/2,23,tr("hit"),()->handAction("hit"),false);hit.active=flag(round(),"canHit")&&!waiting&&!animating();
            var stand=bodyButton(x+(w+5)/2,y,(w-5)/2,23,tr("stand"),()->handAction("stand"),true);stand.active=flag(round(),"canStand")&&!waiting&&!animating();y+=30;
        }else if(activeHand()&&game().equals("chicken")){
            y=paragraph(tr("chicken_choice",money(num(round(),"cashout")),money(num(round(),"nextPayout"))),x+3,y,w-6,CasinoTheme.LIGHT)+8;
            var advance=bodyButton(x,y,(w-5)/2,25,tr("advance"),()->handAction("advance"),false);advance.active=!waiting&&!animating();
            var cashout=bodyButton(x+(w+5)/2,y,(w-5)/2,25,tr("cashout"),()->handAction("cashout"),true);cashout.active=!waiting&&!animating();y+=34;
        }else if(!wide())y=stakeControls(x,y,w);
        return y;
    }
    private int tablePanel(int x,int y,int w){
        int h=game().equals("coin")?286:game().equals("dice")?250:302;final int top=y;
        paintings.add(g->{CasinoTheme.felt(g,x,top,w,h);CasinoTableArt.render(g,font,table(),game(),x,top,w,h,progress(),now(),CasinoPreferences.get().motion);});y+=h+10;
        if(wide())return y;return tableControls(x,y,w);
    }
    private int tableControls(int x,int y,int w){
        JsonObject t=table();String phase=str(t,"phase");boolean seated=flag(t,"seated");
        if(phase.equals("waiting")&&seated){
            y=paragraph(tr("table_lobby",array(t,"seats").size()),x+3,y,w-6,CasinoTheme.LIGHT)+6;
            var start=bodyButton(x,y,(w-5)/2,24,tr("table_start"),()->tableAction("start"),true);start.active=flag(t,"canStart")&&!waiting;
            var leave=bodyButton(x+(w+5)/2,y,(w-5)/2,24,tr("table_leave"),()->tableAction("leave"),false);leave.active=!waiting;y+=33;
        }else if(phase.equals("playing")&&seated){
            if(flag(t,"yourTurn")){
                if(game().equals("blackjack_pvp")){
                    var hit=bodyButton(x,y,(w-5)/2,24,tr("hit"),()->tableAction("hit"),false);hit.active=!waiting;
                    var stand=bodyButton(x+(w+5)/2,y,(w-5)/2,24,tr("stand"),()->tableAction("stand"),true);stand.active=!waiting;y+=32;
                }else{
                    int cell=(w-10)/3;
                    var fold=bodyButton(x,y,cell,24,tr("fold"),()->tableAction("fold"),false);fold.active=!waiting;
                    var call=bodyButton(x+cell+5,y,cell,24,num(t,"call")==0?tr("check"):tr("call",money(num(t,"call"))),()->tableAction(num(t,"call")==0?"check":"call"),true);call.active=!waiting;
                    var allin=bodyButton(x+(cell+5)*2,y,cell,24,tr("allin"),()->tableAction("allin"),false);allin.active=!waiting&&(flag(t,"canRaise")||num(t,"maxRaise")<=num(t,"currentBet"));y+=34;
                    label(tr("raise_target"),x+3,y,w-6,CasinoTheme.MUTED,false);y+=15;raiseInput=input(x,y,w-102,raiseDraft,22,tr("raise_target"));var raise=bodyButton(x+w-96,y,96,22,tr("raise"),this::raiseTable,true);raise.active=flag(t,"canRaise")&&!waiting;y+=30;
                }
            }else y=paragraph(tr("table_wait_turn"),x+3,y,w-6,CasinoTheme.GOLD)+6;
        }else if(!seated||phase.equals("finished")){
            if(phase.equals("waiting"))y=paragraph(tr(game().equals("poker")?"poker_buyin_hint":"table_buyin",money(num(t,"stake"))),x+3,y,w-6,CasinoTheme.GOLD)+6;
            if(game().equals("coin")&&!phase.equals("playing")){
                var heads=bodyButton(x,y,(w-5)/2,22,tr("heads"),()->{remember();coinSide="heads";rebuild();},coinSide.equals("heads"));
                var tails=bodyButton(x+(w+5)/2,y,(w-5)/2,22,tr("tails"),()->{remember();coinSide="tails";rebuild();},coinSide.equals("tails"));y+=29;
                y=paragraph(tr("coin_sides_hint"),x+3,y,w-6,CasinoTheme.MUTED)+6;
            }
            if(!wide())y=stakeControls(x,y,w);
        }
        return y;
    }
    private int tableSummary(int x,int y,int w){
        final int top=y;paintings.add(g->CasinoTheme.plaque(g,x,top,w,111));stat(tr("wallet"),money(num(data,"balance")),x+12,y+12,w-24,CasinoTheme.LIGHT);stat(tr("pot"),money(str(table(),"phase").equals("waiting")?num(table(),"escrow"):num(table(),"pot")),x+12,y+42,w-24,CasinoTheme.GOLD);stat(tr("buyin"),money(num(table(),"stake")),x+12,y+74,w-24,CasinoTheme.MUTED);y+=121;
        if(wide()){y=tableControls(x,y,w);if(!flag(table(),"seated")||str(table(),"phase").equals("finished"))y=stakeControls(x,y,w)+7;}
        if(num(data,"pending")>0&&!animating()){label(tr("pending",money(num(data,"pending"))),x+3,y,w-6,CasinoTheme.GOLD,true);y+=18;var claim=bodyButton(x,y,w,22,tr("claim"),()->{JsonObject args=new JsonObject();args.addProperty("amount",0);request("claim",args);},true);claim.active=!waiting&&flag(data,"economyAvailable");y+=31;}
        y=paragraph(tr("table_privacy"),x+3,y,w-6,CasinoTheme.MUTED)+12;return paragraph(tr("table_leaving"),x+3,y,w-6,CasinoTheme.MUTED)+6;
    }
    private void tableAction(String operation){JsonObject args=new JsonObject();args.addProperty("round",str(table(),"id"));args.addProperty("revision",num(table(),"revision"));request("table_"+operation,args);}
    private void raiseTable(){remember();try{JsonObject args=new JsonObject();args.addProperty("round",str(table(),"id"));args.addProperty("revision",num(table(),"revision"));args.addProperty("amount",parseAmount(raiseDraft));request("table_raise",args);}catch(RuntimeException invalid){localAmountError();}}
    private int stakeControls(int x,int y,int w){
            label(tr("stake"),x+3,y,w-6,CasinoTheme.MUTED,false);y+=14;
            stakeInput=input(x,y,Math.max(60,w-176),stakeDraft,22,tr("stake"));
            int bx=x+Math.max(60,w-176)+5,bw=(w-Math.max(60,w-176)-10)/2;
            bodyButton(bx,y,bw,20,tr("half"),()->adjustStake(false),false);bodyButton(bx+bw+5,y,bw,20,tr("double"),()->adjustStake(true),false);y+=27;
            String key=playKey();
            var play=bodyButton(x,y,w,25,tr(key),this::bet,true);play.active=canBet();y+=32;
            Component restriction=!flag(data,"economyAvailable")?tr("chronicles_required"):shared()?tr("table_join_hint"):flag(data,"busy")?tr("busy"):!affordable()?tr("bank_unavailable"):tr("rules_hint");
            y=paragraph(restriction,x+3,y,w-6,!flag(data,"economyAvailable")||flag(data,"busy")?0xFFDEA286:CasinoTheme.MUTED)+4;
        return y;
    }
    private int summary(int x,int y,int w){
        if(shared())return tableSummary(x,y,w);
        final int top=y;paintings.add(g->CasinoTheme.plaque(g,x,top,w,111));
        stat(tr("wallet"),money(num(data,"balance")),x+12,y+12,w-24,CasinoTheme.LIGHT);stat(tr("bank"),money(num(data,"bank")),x+12,y+42,w-24,CasinoTheme.GOLD);stat(tr("available"),money(num(data,"available")),x+12,y+74,w-24,CasinoTheme.MUTED);y+=121;
        if(wide()&&!activeHand()&&!game().equals("roulette"))y=stakeControls(x,y,w)+7;
        label(tr("bet_limits",money(num(data,"minBet")),money(num(data,"maxBet"))),x+3,y,w-6,CasinoTheme.MUTED,false);y+=19;
        if(num(data,"pending")>0&&!animating()){label(tr("pending",money(num(data,"pending"))),x+3,y,w-6,CasinoTheme.GOLD,true);y+=17;var claim=bodyButton(x,y,w,22,tr("claim"),()->{var a=new JsonObject();a.addProperty("amount",0);request("claim",a);},true);claim.active=!waiting&&flag(data,"economyAvailable");y+=30;}
        y=paragraph(tr("virtual_only"),x+3,y,w-6,CasinoTheme.MUTED)+10;
        label(tr("history"),x+3,y,w-6,CasinoTheme.GOLD,true);y+=18;
        JsonArray history=animating()?new JsonArray():array(data,"history");if(history.isEmpty())y=paragraph(tr(animating()?"settling":"no_history"),x+3,y,w-6,CasinoTheme.MUTED)+8;
        for(int i=0;i<Math.min(7,history.size());i++)if(history.get(i).isJsonObject()){
            var row=history.get(i).getAsJsonObject();final int yy=y;paintings.add(g->g.fill(x,yy,x+w,yy+30,iColor(yy)));
            label(Component.literal(str(row,"playerName")),x+6,y+4,w-12,CasinoTheme.MUTED,false);
            label(Component.translatable("gui.realmcasino.history_"+str(row,"kind")),x+6,y+17,w-90,CasinoTheme.LIGHT,false);label(money(num(row,"amount")),x+w-86,y+17,80,CasinoTheme.GOLD,false);y+=34;
        }
        return y;
    }
    private static int iColor(int y){return (y/34)%2==0?0x3326181A:0x33483231;}
    private void stat(Component title,Component value,int x,int y,int w,int color){label(title,x,y,w,CasinoTheme.MUTED,false);label(value,x,y+12,w,color,true);}
    private int rules(int x,int y,int w){
        label(tr("rules_title"),x+7,y+3,w-14,CasinoTheme.GOLD,true);y+=25;
        int textW=wide()?w-32:w-14;
        y=paragraph(tr(game()+"_rules"),x+7,y,textW,CasinoTheme.LIGHT)+12;
        if(game().equals("slots")){
            y=paragraph(tr("slots_rtp"),x+7,y,textW,CasinoTheme.GOLD)+14;label(tr("slots_triples"),x+7,y,textW,CasinoTheme.LIGHT,true);y+=19;
            int cols=wide()?2:1,cell=(w-12)/cols;
            for(int i=0;i<8;i++){int sx=x+6+(i%cols)*cell,sy=y+(i/cols)*38,idx=i;paintings.add(g->{CasinoTheme.plaque(g,sx,sy,cell-6,33);CasinoTheme.symbol(g,idx,sx+18,sy+16,1);});label(tr("symbol_"+SYMBOLS[i]),sx+37,sy+7,cell-96,CasinoTheme.LIGHT,false);label(Component.literal(TRIPLES[i]+"×"),sx+cell-53,sy+12,42,CasinoTheme.GOLD,true);}
            y+=((8+cols-1)/cols)*38+6;y=paragraph(tr("slots_probability"),x+7,y,textW,CasinoTheme.MUTED)+9;y=paragraph(tr("slots_pair"),x+7,y,textW,CasinoTheme.LIGHT)+6;y=paragraph(tr("slots_none"),x+7,y,textW,CasinoTheme.MUTED)+12;
        }else if(game().equals("roulette"))y=paragraph(tr("roulette_rtp"),x+7,y,textW,CasinoTheme.GOLD)+15;
        else if(game().equals("blackjack")) {y=paragraph(tr("blackjack_returns"),x+7,y,textW,CasinoTheme.GOLD)+12;y=paragraph(tr("blackjack_rtp"),x+7,y,textW,CasinoTheme.MUTED)+12;y=paragraph(tr("blackjack_leaving"),x+7,y,textW,CasinoTheme.LIGHT)+12;}
        if(game().equals("slots_five"))y=paragraph(tr("slots_five_rtp"),x+7,y,textW,CasinoTheme.GOLD)+12;
        if(game().equals("horses"))y=paragraph(tr("horses_rtp"),x+7,y,textW,CasinoTheme.GOLD)+12;
        if(shared())y=paragraph(tr("table_leaving"),x+7,y,textW,CasinoTheme.GOLD)+12;
        if(game().equals("plinko"))y=paragraph(tr("plinko_rtp"),x+7,y,textW,CasinoTheme.GOLD)+12;
        if(game().equals("wheel"))y=paragraph(tr("wheel_rtp"),x+7,y,textW,CasinoTheme.GOLD)+12;
        if(game().equals("chicken"))y=paragraph(tr("chicken_leaving"),x+7,y,textW,CasinoTheme.GOLD)+12;
        y=paragraph(tr("payout_explanation"),x+7,y,textW,CasinoTheme.LIGHT)+12;y=paragraph(tr("server_only"),x+7,y,textW,CasinoTheme.MUTED)+12;y=paragraph(tr("bank_cover"),x+7,y,textW,CasinoTheme.MUTED)+12;return paragraph(tr("virtual_only"),x+7,y,textW,CasinoTheme.GOLD)+12;
    }
    private int owner(int x,int y,int w){
        label(tr("owner_controls"),x+5,y+3,w-10,CasinoTheme.GOLD,true);y+=25;
        if(shared())return ownerConfig(x,y,w);
        if(wide()){
            int cw=(w-14)/2;int end=ownerConfig(x,y,cw);int other=ownerFunds(x+cw+14,y,cw);return Math.max(end,other);
        }
        int end=ownerConfig(x,y,w);return ownerFunds(x,end+17,w);
    }
    private int ownerConfig(int x,int y,int w){
        y=paragraph(tr("owner_rules"),x+4,y,w-8,CasinoTheme.MUTED)+13;
        label(tr("name"),x+3,y,w-6,CasinoTheme.MUTED,false);y+=15;nameInput=input(x,y,w,nameDraft,48,tr("name"));y+=29;
        label(tr("minimum"),x+3,y,w-6,CasinoTheme.MUTED,false);y+=15;minInput=input(x,y,w,minDraft,22,tr("minimum"));y+=29;
        label(tr("maximum"),x+3,y,w-6,CasinoTheme.MUTED,false);y+=15;maxInput=input(x,y,w,maxDraft,22,tr("maximum"));y+=29;
        var save=bodyButton(x,y,w,23,tr("configure"),this::configure,true);save.active=!waiting;y+=31;
        return paragraph(tr("server_limits",money(num(data,"serverMin")),money(num(data,"serverMax"))),x+3,y,w-6,CasinoTheme.MUTED)+6;
    }
    private int ownerFunds(int x,int y,int w){
        final int top=y;paintings.add(g->CasinoTheme.plaque(g,x,top,w,112));stat(tr("bank"),money(num(data,"bank")),x+10,y+10,w-20,CasinoTheme.GOLD);stat(tr("locked"),money(num(data,"reserved")),x+10,y+42,w-20,CasinoTheme.MUTED);stat(tr("available"),money(num(data,"available")),x+10,y+75,w-20,CasinoTheme.LIGHT);y+=123;
        y=paragraph(tr("casino_tax_hint",num(data,"casinoTaxBasisPoints")/100.0, money(num(data,"capital"))),x+3,y,w-6,CasinoTheme.MUTED)+8;
        label(tr("amount"),x+3,y,w-6,CasinoTheme.MUTED,false);y+=15;amountInput=input(x,y,w,amountDraft,22,tr("amount"));y+=28;
        var deposit=bodyButton(x,y,w,23,tr("deposit"),()->funds("deposit"),true);deposit.active=flag(data,"economyAvailable")&&!waiting;y+=29;
        var withdraw=bodyButton(x,y,w,23,tr("withdraw"),()->funds("withdraw"),false);withdraw.active=flag(data,"economyAvailable")&&!waiting&&num(data,"available")>0;y+=31;
        if(num(data,"pending")>0&&!animating()){label(tr("pending",money(num(data,"pending"))),x+3,y,w-6,CasinoTheme.GOLD,false);y+=17;var claim=bodyButton(x,y,w,22,tr("claim"),()->{JsonObject p=new JsonObject();p.addProperty("amount",0);request("claim",p);},true);claim.active=flag(data,"economyAvailable")&&!waiting;y+=29;}
        y=paragraph(tr("owner_bank_hint"),x+3,y,w-6,CasinoTheme.MUTED)+10;return paragraph(tr("owner_limits"),x+3,y,w-6,CasinoTheme.MUTED)+6;
    }
    private void adjustStake(boolean up){remember();try{long current=parseAmount(stakeDraft),next=up?Math.multiplyExact(current,2):current/2;next=Math.clamp(next,num(data,"minBet"),num(data,"maxBet"));if(game().equals("blackjack")&&next%2!=0)next=Math.max(num(data,"minBet"),next-1);stakeDraft=decimal(next);rebuild();}catch(RuntimeException invalid){localAmountError();}}
    private long draftStake(){try{return parseAmount(stakeInput!=null?stakeInput.getValue():stakeDraft);}catch(RuntimeException invalid){return -1;}}
    private boolean affordable(){long amount=draftStake();if(amount<=0)return false;try{long max=pt.realmcasino.domain.CasinoLedger.maximumPayout(pt.realmcasino.domain.CasinoLedger.Kind.valueOf(game().toUpperCase(Locale.ROOT)),amount);return Math.addExact(num(data,"available"),amount)>=max;}catch(RuntimeException overflow){return false;}}
    private boolean canBet(){long amount=draftStake();if(shared())return !waiting&&!animating()&&flag(data,"canJoin")&&flag(data,"economyAvailable")&&amount>=num(data,"minBet")&&amount<=num(data,"maxBet")&&amount<=num(data,"balance")&&amount>0&&(game().equals("poker")||num(table(),"stake")==0||str(table(),"phase").equals("finished")||amount==num(table(),"stake"));return !activeHand()&&!waiting&&!animating()&&!flag(data,"busy")&&flag(data,"economyAvailable")&&amount>=num(data,"minBet")&&amount<=num(data,"maxBet")&&amount>0&&amount<=num(data,"balance")&&affordable()&&(!game().equals("blackjack")||amount%2==0);}
    private String playKey(){return switch(game()){case "slots","slots_five"->"spin";case "horses"->"race_start";case "poker","blackjack_pvp","dice","coin"->"table_join";case "roulette"->"roulette_spin";case "plinko"->"drop_ball";case "wheel"->"wheel_spin";case "chicken"->"chicken_start";default->"deal";};}
    private void bet(){remember();if(!canBet())return;JsonObject args=new JsonObject();args.addProperty("amount",parseAmount(stakeDraft));if(shared()){if(game().equals("coin"))args.addProperty("selection",coinSide);request("table_join",args);return;}if(game().equals("horses"))args.addProperty("number",selectedNumber);request("bet",args);}
    private void handAction(String operation){JsonObject args=new JsonObject();args.addProperty("round",str(round(),"id"));args.addProperty("revision",num(round(),"revision"));request(operation,args);}
    private void funds(String operation){remember();try{long amount=parseAmount(amountDraft);if(amount<=0)throw new IllegalArgumentException();JsonObject args=new JsonObject();args.addProperty("amount",amount);request(operation,args);}catch(RuntimeException invalid){localAmountError();}}
    private void configure(){remember();try{long min=parseAmount(minDraft),max=parseAmount(maxDraft);if(min<=0||max<min)throw new IllegalArgumentException();JsonObject args=new JsonObject();args.addProperty("name",nameDraft);args.addProperty("minBet",min);args.addProperty("maxBet",max);request("configure",args);}catch(RuntimeException invalid){localAmountError();}}
    private void localAmountError(){notice="gui.realmcasino.positive_amount";error=true;rebuild();}
    private void request(String operation,JsonObject args){if(waiting)return;remember();if(!List.of("refresh","close").contains(operation)){args.addProperty("nonce",str(data,"nonce"));args.addProperty("version",num(data,"version"));}waiting=true;waitTicks=0;requestSender.accept(operation,args);if(!operation.equals("refresh"))rebuild();}
    @Override public void onClose(){requestSender.accept("close",new JsonObject());super.onClose();}
    private void label(Component value,int x,int y,int width,int color,boolean bold){paintings.add(g->g.drawString(font,CasinoTheme.fit(font,value,Math.max(1,width),bold),x,y,color,false));}
    private int paragraph(Component value,int x,int y,int width,int color){var lines=font.split(value,Math.max(1,width));for(var line:lines){int yy=y;paintings.add(g->g.drawString(font,line,x,yy,color,false));y+=12;}return y;}
    private EditBox input(int x,int y,int w,String value,int max,Component description){EditBox box=new EditBox(font,x,y,w,20,description);box.setMaxLength(max);box.setValue(value);box.setBordered(false);box.setTextColor(CasinoTheme.LIGHT);box.setTextColorUneditable(CasinoTheme.MUTED);box.setTooltip(Tooltip.create(description));paintings.add(g->{CasinoTheme.plaque(g,x-1,y-2,w+2,24);g.fill(x+3,y+19,x+w-3,y+20,0xFF6B5140);});box.setY(y+6);box.setX(x+5);box.setWidth(Math.max(10,w-10));addRenderableWidget(box);bodyWidgets.add(new BodyWidget(box,y+6));return box;}
    private CasinoButton button(int x,int y,int w,int h,Component value,Runnable action,boolean selected,boolean body){CasinoButton b=addRenderableWidget(new CasinoButton(x,y,w,h,value,action,selected));if(body)bodyWidgets.add(new BodyWidget(b,y));return b;}
    private CasinoButton bodyButton(int x,int y,int w,int h,Component value,Runnable action,boolean selected){return button(x,y,w,h,value,action,selected,true);}
    private int maximumScroll(){return Math.max(0,contentHeight-(bodyBottom-bodyTop));}
    private void positionWidgets(){for(var entry:bodyWidgets){var widget=entry.widget();widget.setY(entry.y()-scroll);widget.visible=widget.getY()>=bodyTop&&widget.getY()+widget.getHeight()<=bodyBottom;if(!widget.visible)widget.setFocused(false);}}
    private void centered(GuiGraphics g,Component value,int cx,int y,int maxWidth,int color,boolean bold){Component fitted=CasinoTheme.fit(font,value,maxWidth,bold);g.drawString(font,fitted,cx-font.width(fitted)/2,y,color,false);}
    private void drawSlots(GuiGraphics g,int x,int y,int w,int h){
        centered(g,tr(game().equals("slots_five")?"slots_five_subtitle":"slots_subtitle"),x+w/2,y+15,w-24,CasinoTheme.MUTED,false);
        int count=game().equals("slots_five")?5:3;int rw=Math.min(87,(w-46)/count),gap=count==5?5:9,total=rw*count+gap*(count-1),left=x+(w-total)/2,top=y+42,rh=110;
        CasinoTheme.plaque(g,left-7,top-8,total+14,rh+16);
        JsonArray results=array(round(),"results");double p=progress();
        for(int reel=0;reel<count;reel++){
            int rx=left+reel*(rw+gap);g.fill(rx,top,rx+rw,top+rh,0xFFBDA276);g.fill(rx+2,top+2,rx+rw-2,top+rh-2,0xFFF4E2BA);
            g.enableScissor(rx+3,top+3-scroll,rx+rw-3,top+rh-3-scroll);
            int result=results.size()==count?results.get(reel).getAsInt():reel;
            double local=Math.clamp(p/(count==5?.55+reel*.1125:reel==0?.68:reel==1?.84:1),0,1),ease=1-Math.pow(1-local,3);
            double offset=result*43+(results.size()==count?(1-ease)*43*8*(3+reel):0),fraction=offset/43-Math.floor(offset/43);int base=(int)Math.floor(offset/43);
            for(int row=-2;row<=2;row++)CasinoTheme.symbol(g,Math.floorMod(base+row,8),rx+rw/2,(int)Math.round(top+rh/2+row*43-fraction*43),Math.max(1,Math.min(2,rw/30)));
            g.disableScissor();g.fill(rx+2,top+2,rx+rw-2,top+12,0x442D2019);g.fill(rx+2,top+rh-12,rx+rw-2,top+rh-2,0x442D2019);
            if(local>=1&&results.size()==count)CasinoTheme.border(g,rx+1,top+rh/2-23,rw-2,46,0xFFB58A42);
        }
        int line=top+rh/2;g.fill(left-6,line,left-1,line+1,CasinoTheme.GOLD);CasinoTheme.diamond(g,left-10,line,3,CasinoTheme.GOLD);g.fill(left+total+1,line,left+total+6,line+1,CasinoTheme.GOLD);CasinoTheme.diamond(g,left+total+10,line,3,CasinoTheme.GOLD);
        centered(g,tr("gross"),x+w/2,y+h-49,w-24,CasinoTheme.MUTED,false);drawOutcome(g,x,y+h-32,w);
    }
    private long totalChips() { return java.util.Arrays.stream(layout).asLongStream().sum(); }

    private int roulettePanel(int x,int y,int w) {
        final int top = y;
        int height = Math.clamp(w * 440 / 1120,120,204);
        int bw = Math.min(w,height*1120/440), left = x+(w-bw)/2;
        boolean wheel = wheelView || animating();
        if (wheel) paintings.add(g -> drawRotor(g,x,top,w,height));
        else {
            paintings.add(g -> g.blit(CLOTH,left,top,bw,height,0,0,1120,440,1120,440));
            for (int id=0;id<layout.length;id++) {
                int col,row,cols=1,rows=1;
                if(id==0){col=0;row=0;rows=3;}
                else if(id<=36){col=1+(id-1)/3;row=2-(id-1)%3;}
                else if(id<40){col=13;row=39-id;}
                else if(id<43){col=1+4*(id-40);row=3;cols=4;}
                else {col=1+2*(id-43);row=4;cols=2;}
                int bx=left+(28+col*76)*bw/1120, by=top+(25+row*78)*height/440;
                int right=left+(28+(col+cols)*76)*bw/1120, bottom=top+(25+(row+rows)*78)*height/440;
                RouletteSpot spot=new RouletteSpot(bx,by,right-bx,bottom-by,id);
                addRenderableWidget(spot);bodyWidgets.add(new BodyWidget(spot,by));
            }
        }
        y+=height+5;
        long total=totalChips();
        final int balanceY = y;
        label(tr("chip_balance",num(data,"chips"),total),x+2,y,w-54,CasinoTheme.GOLD,true);
        paintings.add(g -> {
            if (bettingDeadline != 0) g.drawString(font, Math.max(0,(bettingDeadline-now()+999)/1000)+" s",x+w-44,balanceY,CasinoTheme.LIGHT,false);
        });
        y+=14;
        int[] values={1,5,25,100,500}; int unit=w/values.length;
        for(int i=0;i<values.length;i++){
            int value=values[i];
            bodyButton(x+i*unit,y,unit-2,18,Component.literal(""+value),()->{remember();chip=value;rebuild();},chip==value);
        }
        y+=22;
        int third=w/3;
        bodyButton(x,y,third-2,21,tr(wheel?"chip_board":"chip_wheel"),()->{remember();wheelView=!wheel;rebuild();},false).active=!animating();
        bodyButton(x+third,y,third-2,21,tr("chip_clear"),()->{remember();bettingDeadline=0;java.util.Arrays.fill(layout,0);rebuild();},false).active=!waiting && total>0;
        bodyButton(x+2*third,y,w-2*third,21,tr("roulette_spin"),this::spinChips,true).active=canSpinChips();
        y+=28;
        label(tr("chip_rate",money(num(data,"balance"))),x+2,y,w,CasinoTheme.MUTED,false);y+=15;
        chipInput=input(x,y,third-4,chipQuantity,17,tr("chip_quantity"));
        bodyButton(x+third,y,third-2,21,tr("buy_chips"),()->exchangeChips("buy_chips"),false).active=!waiting&&flag(data,"economyAvailable");
        bodyButton(x+2*third,y,w-2*third,21,tr("redeem_chips"),()->exchangeChips("redeem_chips"),false).active=!waiting&&flag(data,"economyAvailable");
        return y+26;
    }
    private void exchangeChips(String operation) {
        remember();
        try {
            long quantity=Long.parseLong(chipQuantity.trim());
            if(quantity<=0)throw new NumberFormatException();
            JsonObject args=new JsonObject();args.addProperty("amount",quantity);request(operation,args);
        } catch(NumberFormatException e){localAmountError();}
    }
    private boolean canSpinChips() {
        long total = totalChips();
        return total > 0 && !waiting && !animating() && !flag(data,"busy") && total >= num(data,"minBet")
                && total <= num(data,"maxBet") && total <= num(data,"chips");
    }
    private void spinChips() {
        bettingDeadline = 0;
        JsonObject args=new JsonObject();
        args.addProperty("layout",java.util.Arrays.stream(layout).mapToObj(Integer::toString).collect(java.util.stream.Collectors.joining(",")));
        request("roulette_spin",args);
    }
    private final class RouletteSpot extends AbstractButton {
        final int id;
        RouletteSpot(int x,int y,int w,int h,int id) {
            super(x,y,w,h,spotName(id));this.id=id;
            setTooltip(Tooltip.create(tr("chip_place",spotName(id),layout[id])));
        }
        @Override public void onPress(){
            long next=totalChips()+chip;
            if(waiting||next>num(data,"chips")||next>num(data,"maxBet"))return;
            remember();layout[id]+=chip;
            if (bettingDeadline==0) bettingDeadline=now()+14_000;
            rebuild();
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput out){defaultButtonNarrationText(out);}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),cx=x+getWidth()/2,cy=y+getHeight()/2;
            if(isHoveredOrFocused())g.fill(x,y,x+getWidth(),y+getHeight(),0x38FFF1C6);
            if(layout[id]==0)return;
            int radius=Math.min(9,Math.min(getWidth(),getHeight())/2-1);
            CasinoTheme.disk(g,cx,cy+2,radius,0xFF403322);
            CasinoTheme.disk(g,cx,cy,radius,0xFFF7E4AE);
            CasinoTheme.disk(g,cx,cy,radius-2,0xFF25735E);
            g.drawCenteredString(font,Integer.toString(layout[id]),cx,cy-4,0xFFFFF1CF);
        }
    }
    private static Component spotName(int id){
        if(id<=36)return Component.literal(""+id);
        if(id<40)return tr("chip_column",id-36);
        if(id<43)return tr("chip_dozen",id-39);
        return new Component[]{Component.literal("1–18"),tr("even"),tr("red"),tr("black"),tr("odd"),Component.literal("19–36")}[id-43];
    }
    private void drawRotor(GuiGraphics g,int x,int y,int w,int h){
        CasinoTheme.felt(g,x,y,w,h);
        JsonArray results=array(round(),"results");
        int result=results.isEmpty()?0:results.get(0).getAsInt(),index=0;
        for(int i=0;i<WHEEL.length;i++)if(WHEEL[i]==result)index=i;
        double p=progress(), remaining=Math.pow(1-p,3);
        float angle=(float)(-Math.PI/2-(index+.5)*Math.TAU/37+remaining*Math.TAU*4);
        int cx=x+w/2,cy=y+h/2-5,r=(h-25)/2;
        g.pose().pushPose();g.pose().translate(cx,cy,0);g.pose().scale(1.15f,.94f,1);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation(angle));
        g.blit(ROTOR,-r,-r,r*2,r*2,0,0,512,512,512,512);g.pose().popPose();
        double ball=-Math.PI/2-remaining*Math.TAU*5, orbit=r*(.575+.30*(1-p*p));
        int bx=cx+(int)(Math.cos(ball)*orbit*1.15),by=cy+(int)(Math.sin(ball)*orbit*.94);
        CasinoTheme.disk(g,bx,by,3,0xFFEADBB8);g.fill(bx-1,by-2,bx+1,by,0xFFFFFFFF);
        if(!results.isEmpty()&&p>=1)centered(g,tr("chip_result",result,num(round(),"payout")),cx,y+h-14,w-12,CasinoTheme.GOLD,true);
    }
    static String cardText(int id){if(id<0)return "";int rank=id%13+1;String value=rank==1?"A":rank==11?"J":rank==12?"Q":rank==13?"K":""+rank;return value+"SHCD".charAt(id/13);}
    static int total(JsonArray cards){int sum=0,aces=0;for(var value:cards){int id=value.getAsInt();if(id<0)return -1;int rank=id%13+1;if(rank==1){sum+=11;aces++;}else sum+=Math.min(10,rank);}while(sum>21&&aces-->0)sum-=10;return sum;}
    private void drawBlackjack(GuiGraphics g,int x,int y,int w,int h){
        JsonArray dealer=array(round(),"dealerCards"),player=array(round(),"playerCards");
        centered(g,tr("dealer"),x+w/2,y+13,w-20,CasinoTheme.GOLD,true);drawHand(g,dealer,x+14,y+30,w-28,63,true);
        centered(g,tr("you"),x+w/2,y+118,w-20,CasinoTheme.GOLD,true);drawHand(g,player,x+14,y+135,w-28,63,false);
        if(player.isEmpty()){centered(g,tr("blackjack_subtitle"),x+w/2,y+83,w-24,CasinoTheme.MUTED,false);centered(g,tr("ready"),x+w/2,y+199,w-24,CasinoTheme.MUTED,false);}
        else {int playerTotal=total(player);centered(g,tr("total",playerTotal),x+w/2,y+204,w-24,CasinoTheme.LIGHT,true);}
        drawOutcome(g,x,y+h-16,w);
    }
    private void drawHand(GuiGraphics g,JsonArray cards,int x,int y,int w,int h,boolean dealer){
        if(cards.isEmpty()){CasinoTheme.border(g,x+w/2-21,y,42,h,0xFF41694F);CasinoTheme.diamond(g,x+w/2,y+h/2,4,0xFF41694F);return;}
        int cw=42,spacing=Math.min(49,Math.max(12,(w-cw)/Math.max(1,cards.size()-1))),full=cw+(cards.size()-1)*spacing,left=x+(w-full)/2;
        double p=progress();for(int i=0;i<cards.size();i++){
            int id=cards.get(i).getAsInt();boolean hidden=id<0;double local=CasinoPreferences.get().motion?Math.clamp(p*2.2-i*.16-(dealer?.12:0),0,1):1;
            int offset=(int)Math.round((1-local)*30);float reveal=(float)Math.min(1,local*1.7);
            CasinoTheme.card(g,font,cardText(id),left+i*spacing+offset,y-offset/3,cw,h,hidden,reveal);
        }
        if(dealer){int value=total(cards);if(value>=0&&!animating())centered(g,tr("total",value),x+w/2,y+h+6,w,CasinoTheme.MUTED,false);}
    }
    private void drawArcade(GuiGraphics g,int x,int y,int w,int h){
        centered(g,tr(game()+"_subtitle"),x+w/2,y+15,w-24,CasinoTheme.GOLD,true);
        if(game().equals("plinko"))CasinoArcadeArt.plinko(g,font,x,y,w,array(round(),"results"),progress());
        else if(game().equals("wheel"))CasinoArcadeArt.wheel(g,font,x,y,w,array(round(),"results"),progress());
        else if(game().equals("horses"))CasinoRaceArt.render(g,font,x,y,w,h,array(round(),"results"),(int)num(round(),"selectionNumber"),progress());
        else {
            CasinoArcadeArt.chicken(g,font,x,y,w,(int)num(round(),"steps"),animationFromStep,flag(round(),"crashed"),progress(),now(),CasinoPreferences.get().motion);
            centered(g,tr("chicken_progress",num(round(),"steps")),x+w/2,y+198,w-24,CasinoTheme.MUTED,false);
        }
        drawOutcome(g,x,y+h-24,w);
    }
    private void drawOutcome(GuiGraphics g,int x,int y,int w){
        JsonObject r=round();if(str(r,"id").isBlank()){centered(g,tr("no_round"),x+w/2,y,w-24,CasinoTheme.GOLD,true);return;}
        if(animating()){centered(g,tr("settling"),x+w/2,y,w-20,CasinoTheme.MUTED,false);return;}
        if(activeHand()){centered(g,tr(game().equals("chicken")?"chicken_choose":"your_turn"),x+w/2,y,w-20,CasinoTheme.LIGHT,false);return;}
        long payout=num(r,"payout"),stake=num(r,"stake");Component text=payout>stake?tr("won",money(payout-stake)):payout==stake?tr("push"):tr("lost",money(stake-payout));
        centered(g,text,x+w/2,y,w-20,payout>=stake?CasinoTheme.GOLD:0xFFD6A49B,true);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        g.fill(0,0,width,height,0x770B0D0C);CasinoTheme.frame(g,px,py,pw,ph);
        if(!compact()){CasinoTheme.crown(g,px+35,py+26,2);g.drawString(font,CasinoTheme.fit(font,Component.literal(str(data,"name")),pw-275,true),px+63,py+16,CasinoTheme.LIGHT,false);g.drawString(font,CasinoTheme.fit(font,tr(game()),pw-280,false),px+63,py+31,CasinoTheme.MUTED,false);}
        else g.drawString(font,CasinoTheme.fit(font,Component.literal(str(data,"name")),pw-109,true),px+17,py+16,CasinoTheme.LIGHT,false);
        g.enableScissor(px+12,bodyTop,px+pw-12,bodyBottom);g.pose().pushPose();g.pose().translate(0,-scroll,0);for(var paint:paintings)paint.accept(g);g.pose().popPose();g.disableScissor();
        int max=maximumScroll();if(max>0){int track=bodyBottom-bodyTop,thumb=Math.max(12,track*track/Math.max(1,contentHeight)),top=bodyTop+(track-thumb)*scroll/max;g.fill(px+pw-11,bodyTop,px+pw-9,bodyBottom,0xFF664745);g.fill(px+pw-12,top,px+pw-9,top+thumb,CasinoTheme.GOLD);}
        g.fill(px+17,bodyBottom+5,px+pw-17,bodyBottom+6,0xFF795E3F);
        Component status=waiting?tr("waiting"):!notice.isBlank()?Component.translatable(notice):tr("virtual_only");g.drawString(font,CasinoTheme.fit(font,status,pw-122,false),px+17,py+ph-23,error?0xFFF1AAA0:CasinoTheme.MUTED,false);
        super.render(g,mouseX,mouseY,partial);
        if(stakeInput!=null){for(var entry:bodyWidgets)if(entry.widget() instanceof CasinoButton b&&tr(playKey()).getString().equals(b.getMessage().getString()))b.active=canBet();}
    }
    @Override public boolean mouseScrolled(double mouseX,double mouseY,double horizontal,double vertical){if(mouseX>=px&&mouseX<px+pw&&mouseY>=bodyTop&&mouseY<bodyBottom){remember();scroll=Math.clamp(scroll-(int)(vertical*29),0,maximumScroll());positionWidgets();return true;}return super.mouseScrolled(mouseX,mouseY,horizontal,vertical);}
    private final class CasinoButton extends AbstractButton{
        private final Runnable press;private final boolean selected;
        CasinoButton(int x,int y,int w,int h,Component text,Runnable press,boolean selected){super(x,y,w,h,text);this.press=press;this.selected=selected;setTooltip(Tooltip.create(text));}
        @Override public void onPress(){if(active)press.run();}
        @Override protected void updateWidgetNarration(NarrationElementOutput output){defaultButtonNarrationText(output);}
        @Override protected void renderWidget(GuiGraphics g,int mouseX,int mouseY,float partial){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();boolean hover=active&&isHoveredOrFocused();
            g.fill(x,y,x+w,y+h,hover?0xFFFFDA8D:selected?CasinoTheme.GOLD:0xFF8D6D42);
            g.fill(x+1,y+1,x+w-1,y+h-1,!active?0xFF3C3435:selected?0xFF356048:hover?0xFF613744:CasinoTheme.VELVET);g.fill(x+2,y+2,x+w-2,y+3,!active?0xFF524346:selected?0xFF6D8658:0xFF845365);
            if(selected&&active){g.fill(x+4,y+h-3,x+w-4,y+h-2,0xFF8C9A63);CasinoTheme.diamond(g,x+8,y+h/2,1,CasinoTheme.GOLD);CasinoTheme.diamond(g,x+w-9,y+h/2,1,CasinoTheme.GOLD);}
            Component fitted=CasinoTheme.fit(font,getMessage(),w-(w<45?4:selected?20:10),true);g.drawString(font,fitted,x+(w-font.width(fitted))/2,y+(h-8)/2,active?CasinoTheme.LIGHT:0xFF9D9181,false);
        }
    }
}
