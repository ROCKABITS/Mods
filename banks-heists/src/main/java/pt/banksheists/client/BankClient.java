package pt.banksheists.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
    private static final int MAX_STARS=5, STAR_SIZE=13, STAR_GAP=2, HUD_MARGIN=9;
    private static final ResourceLocation FULL_STAR=BanksHeists.id("hud/wanted_full");
    private static final ResourceLocation EMPTY_STAR=BanksHeists.id("hud/wanted_empty");
    private static int stars;
    private static boolean extracting;
    private static long alertUntil;
    private BankClient(){}

    public static void receive(CompoundTag data){
        Minecraft mc=Minecraft.getInstance();
        switch(data.getString("event")){
            case "extraction" -> extracting=data.getBoolean("active");
            case "alert" -> alertUntil=System.currentTimeMillis()+6500;
            case "wanted" -> {
                stars=Math.clamp(data.getInt("stars"),0,MAX_STARS);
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
        stars=0;alertUntil=0;extracting=false;NEARBY.clear();
    }
    @SubscribeEvent public static void gui(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.options.hideGui||mc.player==null)return;
        GuiGraphics g=event.getGuiGraphics();
        int nextY=HUD_MARGIN;
        if(stars>0){
            int effectRows=0;
            for(var effect:mc.player.getActiveEffects()){
                if(effect.showIcon())effectRows=Math.max(effectRows,effect.getEffect().value().isBeneficial()?1:2);
            }
            nextY+=effectRows*26+(effectRows>0&&mc.isDemo()?15:0);
            int width=MAX_STARS*STAR_SIZE+(MAX_STARS-1)*STAR_GAP;
            int x=g.guiWidth()-HUD_MARGIN-width;
            for(int i=0;i<MAX_STARS;i++){
                g.blitSprite(i<stars?FULL_STAR:EMPTY_STAR,x+i*(STAR_SIZE+STAR_GAP),nextY,STAR_SIZE,STAR_SIZE);
            }
            nextY+=STAR_SIZE+4;
        }
        if(extracting){
            int x=g.guiWidth()-160;
            frame(g,x,nextY,151,35,GOLD);
            g.drawString(mc.font,"ESCAPING · BAG SEALED",x+7,nextY+7,GOLD,false);
            g.drawString(mc.font,"Leave with the loot bag.",x+7,nextY+20,WHITE,false);
            nextY+=39;
        }
        if(System.currentTimeMillis()<alertUntil){
            int w=Math.min(244,g.guiWidth()-16),x=(g.guiWidth()-w)/2,y=nextY;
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
