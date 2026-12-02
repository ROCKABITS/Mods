package pt.banksheists.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import pt.banksheists.BanksHeists;

@EventBusSubscriber(modid=BanksHeists.ID,value=Dist.CLIENT)
public final class BankClient {
    static final int PANEL=0xff1b222a, DARK=0xff12191f, LINE=0xff3b4b54;
    static final int WHITE=0xffe9eff1, GREY=0xffa9bbc2, GOLD=0xffffd37a, MINT=0xff86ddb7, RED=0xffff9a82;
    private static final Map<UUID,Integer> NEARBY=new HashMap<>();
    private static int stars,seconds;
    private static boolean paused,extracting;
    private static long alertUntil;
    private BankClient(){}

    public static void receive(CompoundTag data){
        Minecraft mc=Minecraft.getInstance();
        switch(data.getString("event")){
            case "extraction" -> extracting=data.getBoolean("active");
            case "alert" -> alertUntil=System.currentTimeMillis()+6500;
            case "wanted" -> {
                stars=data.getInt("stars");seconds=data.getInt("seconds");paused=data.getBoolean("combat");
                NEARBY.clear();
                for(Tag t:data.getList("nearby",Tag.TAG_COMPOUND)){
                    CompoundTag other=(CompoundTag)t;
                    NEARBY.put(other.getUUID("player"),other.getInt("stars"));
                }
            }
            case "screen" -> {
                if(mc.screen instanceof BankScreen screen&&screen.token.equals(data.getUUID("session")))screen.update(data);
                else mc.setScreen(new BankScreen(data));
            }
            case "close" -> {if(mc.screen instanceof BankScreen)mc.setScreen(null);}
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        stars=0;seconds=0;alertUntil=0;extracting=false;NEARBY.clear();
    }
    @SubscribeEvent public static void gui(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.options.hideGui||mc.player==null)return;
        GuiGraphics g=event.getGuiGraphics();
        if(stars>0){
            int x=g.guiWidth()-151,y=9;
            frame(g,x,y,142,paused?43:32,GOLD);
            g.drawString(mc.font,"WANTED",x+8,y+7,GOLD,false);
            String time=seconds>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60):
                String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
            g.drawString(mc.font,time,x+133-mc.font.width(time),y+7,WHITE,false);
            for(int i=0;i<5;i++)g.drawString(mc.font,i<stars?"★":"☆",x+8+13*i,y+19,i<stars?GOLD:GREY,false);
            if(paused)g.drawString(mc.font,"In combat · timer paused",x+8,y+31,GREY,false);
        }
        if(extracting){
            int x=g.guiWidth()-160;
            frame(g,x,9,151,35,GOLD);
            g.drawString(mc.font,"ESCAPING · BAG SEALED",x+7,16,GOLD,false);
            g.drawString(mc.font,"Leave with the loot bag.",x+7,29,WHITE,false);
        }
        if(System.currentTimeMillis()<alertUntil){
            int w=Math.min(244,g.guiWidth()-16),x=(g.guiWidth()-w)/2,y=stars>0?57:10;
            frame(g,x,y,w,40,RED);
            g.drawCenteredString(mc.font,"PUBLIC VAULT ROBBED",g.guiWidth()/2,y+7,RED);
            g.drawCenteredString(mc.font,"Contract available in Contracts & Bounties.",g.guiWidth()/2,y+23,WHITE);
        }
    }
    @SubscribeEvent public static void names(RenderNameTagEvent event){
        if(!NEARBY.containsKey(event.getEntity().getUUID()))return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||!mc.player.hasLineOfSight(event.getEntity())||mc.player.distanceToSqr(event.getEntity())>32*32)return;
        int n=NEARBY.get(event.getEntity().getUUID());
        event.setContent(event.getOriginalContent().copy().append(Component.literal("  "+"★".repeat(n)).withStyle(s->s.withColor(GOLD))));
    }
    static void frame(GuiGraphics g,int x,int y,int w,int h,int accent){
        g.fill(x,y,x+w,y+h,DARK);
        g.renderOutline(x,y,w,h,LINE);
        g.fill(x+1,y+1,x+w-1,y+2,accent);
    }
}
