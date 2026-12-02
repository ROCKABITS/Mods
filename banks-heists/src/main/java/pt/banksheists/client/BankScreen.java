package pt.banksheists.client;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import pt.banksheists.Net;

import static pt.banksheists.client.BankClient.*;

final class BankScreen extends Screen {
    private static final int W=336,H=202,SLOT=19;
    private double scale,screenOffsetX,screenOffsetY;
    final UUID token;
    private CompoundTag view;
    private String mode="";
    private EditBox entry;
    private boolean priority;
    private int x,y,needle,selected=-1,detailScroll;
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable run){
        boolean inside(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }

    BankScreen(CompoundTag data){
        super(Component.literal("Banks & Heists"));token=data.getUUID("session");view=data;
    }
    @Override protected void init(){
        scale=Math.min(1,Math.min((width-8d)/W,(height-8d)/H));
        screenOffsetX=(width-W*scale)/2;screenOffsetY=(height-H*scale)/2;
        x=0;y=0;
        configure(view.getString("screen"));
    }
    void update(CompoundTag value){
        view=value;
        if(!mode.equals(value.getString("screen")))configure(value.getString("screen"));
    }
    private void configure(String next){
        if(!mode.equals(next)){selected=-1;priority=false;detailScroll=0;needle=0;}
        clearWidgets();entry=null;mode=next;
        if(mode.equals("vault")&&view.getBoolean("owner")||mode.equals("treasury")){
            entry=new EditBox(font,x+203,y+76,117,17,Component.literal("Value"));
            entry.setMaxLength(40);
            entry.setHint(Component.literal(mode.equals("treasury")?"Amount in euros":"Vault or player name"));
            addRenderableWidget(entry);setFocused(null);
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        send("close",0,0,"");super.onClose();
    }
    private void send(String action,int slot,int amount,String text){Net.action(token,action,slot,amount,text);}
    private void send(String action){send(action,0,0,"");}
    @Override public boolean mouseClicked(double mx,double my,int button){
        mx=(mx-screenOffsetX)/scale;my=(my-screenOffsetY)/scale;
        if(super.mouseClicked(mx,my,button))return true;
        if(button==0)for(Hit h:hits)if(h.inside(mx,my)){h.run.run();return true;}
        if((button==0||button==1)&&List.of("vault","loot").contains(mode)){
            int slot=hitSlot(mx,my,x+12,y+39,27);
            if(slot>=0){
                if(mode.equals("loot"))send("pick",slot,button,"");
                else if(priority&&view.getBoolean("owner"))send("priority",slot,0,"");
                else send("withdraw",slot,button,"");
                return true;
            }
            if(mode.equals("vault")){
                slot=hitSlot(mx,my,x+12,y+116,36);
                if(slot>=0){send("deposit",slot,button,"");return true;}
            }
        }
        return false;
    }
    private static int hitSlot(double mx,double my,int left,int top,int n){
        if(mx<left||mx>=left+9*SLOT||my<top||my>=top+n/9*SLOT)return -1;
        return (int)(mx-left)/SLOT+9*((int)(my-top)/SLOT);
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(List.of("board","intake","treasury_history","vault_history").contains(mode)&&selected>=0){
            detailScroll=Math.max(0,detailScroll-(int)Math.signum(dy));return true;
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(mode.equals("lock")){
            if(key==GLFW.GLFW_KEY_A||key==GLFW.GLFW_KEY_LEFT){needle=Math.max(0,needle-1);return true;}
            if(key==GLFW.GLFW_KEY_D||key==GLFW.GLFW_KEY_RIGHT){needle=Math.min(8,needle+1);return true;}
            if(key==GLFW.GLFW_KEY_E||key==GLFW.GLFW_KEY_ENTER){send("align",needle,0,"");return true;}
        }
        return super.keyPressed(key,scan,mods);
    }
    private String titleText(){
        return switch(mode){
            case "counter"->"My vaults";case "vault"->view.getString("title");
            case "lock"->"Crack the lock";case "loot"->"Choose your loot";
            case "treasury_loot"->"Extract the Treasury bag";case "treasury"->"Treasury balance";
            case "treasury_history"->"Heist log";case "vault_history"->"Vault activity log";case "board"->"Active bounties";
            case "intake"->"Hand over fugitive";default->"Lock still engaged";
        };
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float delta) {}
    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(0,0,width,height,0x990c1115);hits.clear();
        g.pose().pushPose();g.pose().translate(screenOffsetX,screenOffsetY,0);g.pose().scale((float)scale,(float)scale,1);
        int panelMouseX=(int)((mx-screenOffsetX)/scale),panelMouseY=(int)((my-screenOffsetY)/scale);
        frame(g,x,y,W,H,List.of("lock","loot","intake","board").contains(mode)?GOLD:MINT);
        g.fill(x+1,y+2,x+W-1,y+H-1,PANEL);
        g.drawString(font,titleText(),x+12,y+10,WHITE,false);
        g.fill(x+12,y+24,x+W-12,y+25,LINE);
        switch(mode){
            case "vault" -> vault(g);
            case "loot" -> loot(g);
            case "lock" -> lock(g);
            case "treasury","treasury_loot" -> treasury(g);
            case "counter","intake","board","treasury_history","vault_history" -> list(g);
            default -> {lines(g,"The vault locked again. All items are still inside.",x+12,y+36,296,GREY,4);button(g,"Close",x+12,y+162,100,this::onClose,false);}
        }
        super.render(g,panelMouseX,panelMouseY,delta);
        g.pose().popPose();
        tooltip(g,panelMouseX,panelMouseY,mx,my);
    }
    private void text(GuiGraphics g,String t,int a,int b,int color){g.drawString(font,t,a,b,color,false);}
    private void lines(GuiGraphics g,String value,int a,int b,int width,int c,int max){
        int n=0;
        for(var line:font.split(Component.literal(value),width)){
            if(n>=max)break;g.drawString(font,line,a,b+n*11,c,false);n++;
        }
    }
    private void button(GuiGraphics g,String label,int a,int b,int w,Runnable click,boolean primary){
        g.fill(a,b,a+w,b+17,primary?MINT:0xff232d36);g.renderOutline(a,b,w,17,LINE);
        text(g,font.plainSubstrByWidth(label,w-9),a+5,b+5,primary?DARK:WHITE);
        hits.add(new Hit(a,b,w,17,click));
    }
    private ItemStack[] contents(){
        ItemStack[] stacks=new ItemStack[27];Arrays.fill(stacks,ItemStack.EMPTY);
        for(Tag item:view.getList("items",Tag.TAG_COMPOUND)){
            CompoundTag t=(CompoundTag)item;int i=t.getInt("slot");
            if(i>=0&&i<stacks.length)stacks[i]=ItemStack.parse(minecraft.player.registryAccess(),t.get("stack")).orElse(ItemStack.EMPTY);
        }
        return stacks;
    }
    private CompoundTag mark(int i){
        for(Tag t:view.getList("marks",Tag.TAG_COMPOUND)){
            var mark=(CompoundTag)t;
            if(mark.getInt("slot")==i)return mark;
        }
        return null;
    }
    private void cell(GuiGraphics g,ItemStack item,int a,int b,int border,String note){
        g.fill(a,b,a+18,b+18,DARK);g.renderOutline(a,b,18,18,border);
        if(!item.isEmpty()){
            g.renderItem(item,a+1,b+1);g.renderItemDecorations(font,item,a+1,b+1);
        }
        if(!note.isEmpty())text(g,note,a+2,b+2,border);
    }
    private void grid(GuiGraphics g,ItemStack[] contents,int a,int b,boolean isVault){
        int[] values=view.getIntArray(isVault?"priority":"picked");
        for(int i=0;i<contents.length;i++){
            int state=i<values.length?values[i]:0;
            boolean stolen=isVault&&mark(i)!=null;
            int edge=stolen?RED:state>0?GOLD:LINE;
            String badge=stolen?"!":state>0&&(!isVault||priority)?Integer.toString(state):"";
            cell(g,contents[i],a+(i%9)*SLOT,b+(i/9)*SLOT,edge,badge);
        }
    }
    private void vault(GuiGraphics g){
        text(g,"VAULT INVENTORY",x+12,y+28,MINT);
        grid(g,contents(),x+12,y+39,true);
        text(g,"YOUR INVENTORY",x+12,y+104,GREY);
        for(int i=0;i<36;i++)cell(g,minecraft.player.getInventory().getItem(i),
            x+12+(i%9)*SLOT,y+116+(i/9)*SLOT,LINE,"");
        if(view.getBoolean("owner")){
            text(g,view.getInt("spent")+" / 6 priority points",x+203,y+33,GOLD);
            button(g,priority?"Finish priorities":"Set priorities",x+203,y+47,117,()->priority=!priority,false);
            button(g,"Rename vault",x+203,y+96,117,()->send("rename",0,0,entry.getValue()),false);
            button(g,"Grant full access",x+203,y+116,117,()->send("grant",0,3,entry.getValue()),false);
            button(g,"Deposit only",x+203,y+135,71,()->send("grant",0,1,entry.getValue()),false);
            button(g,"Revoke",x+276,y+135,44,()->send("grant",0,0,entry.getValue()),false);
            button(g,"Activity log",x+203,y+155,117,()->send("history"),false);
            if(view.getInt("recovered")>0&&view.getBoolean("direct"))
                button(g,"Recover ("+view.getInt("recovered")+")",x+203,y+178,117,()->send("recovered"),true);
        }else lines(g,"Shared vault",x+203,y+35,117,GREY,3);
        if(!view.getBoolean("direct"))button(g,"Back",x+203,y+178,117,()->send("back"),false);
    }
    private void loot(GuiGraphics g){
        text(g,"INSIDE THE VAULT",x+12,y+28,GOLD);
        grid(g,contents(),x+12,y+39,false);
        lines(g,"Left-click for a stack, right-click to add one. Loot stays in the vault until you leave with the bag.",x+12,y+107,173,GREY,5);
        var selected=Arrays.stream(view.getIntArray("picked")).sum();
        text(g,"SEALED LOOT BAG",x+203,y+40,GOLD);
        text(g,selected+" items selected",x+203,y+58,WHITE);
        button(g,"Seal bag",x+203,y+106,117,()->send("seal"),true);
        button(g,"Cancel",x+203,y+126,117,this::onClose,false);
    }
    private void lock(GuiGraphics g){
        text(g,"ALIGNED  "+view.getInt("aligned")+" / 3",x+12,y+35,MINT);
        text(g,"ATTEMPTS  "+(3-view.getInt("misses"))+" / 3",x+130,y+35,GREY);
        text(g,String.format(Locale.ROOT,"00:%02d",view.getInt("seconds")),x+284,y+35,GOLD);
        int target=view.getInt("target");
        for(int i=0;i<9;i++){
            int a=x+14+i*34,b=y+72;
            int color=i==target?GOLD:i==needle?MINT:LINE;
            g.fill(a,b,a+30,b+31,DARK);g.renderOutline(a,b,30,31,color);
            g.drawCenteredString(font,i==needle?"◆":i==target?"◇":"·",a+15,b+12,color);
            int index=i;
            hits.add(new Hit(a,b,30,31,()->needle=index));
        }
        lines(g,"Line up the piece with the target.",x+14,y+116,295,WHITE,3);
        button(g,"Confirm alignment",x+14,y+144,126,()->send("align",needle,0,""),true);
        text(g,"A / D  Move     E  Confirm     ESC  Exit",x+14,y+180,GREY);
    }
    private void treasury(GuiGraphics g){
        text(g,mode.equals("treasury")?"AVAILABLE BALANCE":"FUNDS IN THE SEALED BAG",x+12,y+35,MINT);
        text(g,view.getString("amount"),x+12,y+54,WHITE);
        if(mode.equals("treasury")){
            text(g,"COMMITTED FUNDS",x+203,y+35,GOLD);
            text(g,view.getString("committed"),x+203,y+54,WHITE);
            lines(g,"Public funds and payments use the Realm Origins wallet.",x+12,y+79,170,GREY,4);
            button(g,"Deposit",x+203,y+101,117,()->send("deposit",0,0,entry.getValue()),true);
            button(g,"Withdraw",x+203,y+122,117,()->send("withdraw",0,0,entry.getValue()),false);
            button(g,"Heist log",x+12,y+161,115,()->send("history"),false);
        }else{
            lines(g,"Cross the exit with the bag to complete the heist. A Treasury heist gives you five wanted stars.",x+12,y+77,307,GREY,5);
            button(g,"Take bag",x+12,y+147,120,()->send("seal"),true);
        }
    }
    private void list(GuiGraphics g){
        ListTag rows=view.getList("rows",Tag.TAG_COMPOUND);
        if(rows.isEmpty())text(g,mode.equals("counter")?"No vaults. Place a personal vault to create one.":"No entries.",x+12,y+37,GREY);
        for(int i=0;i<rows.size();i++){
            int row=i,b=y+32+17*i;
            CompoundTag tag=rows.getCompound(i);
            String title=font.plainSubstrByWidth(tag.getString("title"),145);
            button(g,title,x+12,b,155,()->{
                if(mode.equals("counter"))send("select",row,0,"");else {selected=row;detailScroll=0;}
            },row==selected);
        }
        if(selected>=0&&selected<rows.size()&&!mode.equals("counter")){
            CompoundTag t=rows.getCompound(selected);
            String[] details=t.getString("detail").split("\\n");
            int out=0;
            for(int i=Math.min(detailScroll,Math.max(0,details.length-1));i<details.length&&out<9;i++){
                for(var line:font.split(Component.literal(details[i]),143)){
                    if(out==9)break;
                    g.drawString(font,line,x+179,y+33+(out++)*11,i==0?GOLD:GREY,false);
                }
            }
            if(mode.equals("board"))
                button(g,"Print wanted poster",x+180,y+161,135,()->send("poster",selected,0,""),false);
            if(mode.equals("board")&&!t.getBoolean("accepted"))
                button(g,"Accept contract",x+180,y+141,135,()->send("accept",selected,0,""),true);
            if(mode.equals("intake"))button(g,"Confirm handover",x+180,y+141,135,()->send("deliver",selected,0,""),true);
        }
        button(g,"Prev",x+12,y+171,52,()->{selected=-1;send("back");},false);
        button(g,"Next",x+68,y+171,52,()->{selected=-1;send("next");},false);
        text(g,"Page "+(view.getInt("page")+1),x+129,y+176,GREY);
        if(mode.equals("treasury_history"))button(g,"Treasury balance",x+202,y+171,118,()->send("return"),false);
        if(mode.equals("vault_history"))button(g,"Vault inventory",x+202,y+171,118,()->send("return"),false);
    }
    private void tooltip(GuiGraphics g,int panelX,int panelY,int mx,int my){
        if(!List.of("vault","loot").contains(mode))return;
        int i=hitSlot(panelX,panelY,x+12,y+39,27);
        if(i>=0){
            var mark=mode.equals("vault")?mark(i):null;
            if(mark!=null){
                var tip=new ArrayList<Component>();tip.add(Component.literal(mark.getString("title")));
                for(String line:mark.getString("detail").split("\\n"))tip.add(Component.literal(line));
                g.renderComponentTooltip(font,tip,mx,my);
            }else{
                ItemStack stack=contents()[i];if(!stack.isEmpty())g.renderTooltip(font,stack,mx,my);
            }
        }
    }
}
