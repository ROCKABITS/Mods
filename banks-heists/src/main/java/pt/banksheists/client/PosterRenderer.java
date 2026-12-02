package pt.banksheists.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import pt.banksheists.*;
import pt.cronicasrp.domain.Money;

@EventBusSubscriber(modid=BanksHeists.ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class PosterRenderer implements BlockEntityRenderer<PosterEntity> {
    private static final ResourceLocation PAPER=BanksHeists.id("textures/entity/wanted_poster.png");
    private static final ResourceLocation STAMP=BanksHeists.id("textures/entity/captured.png");
    private static final ResourceLocation STAR=BanksHeists.id("textures/entity/wanted_star.png");
    private static final int INK=0xff33251c, RED=0xff832e22;
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event){
        event.registerBlockEntityRenderer(BanksHeists.POSTER_ENTITY.get(),ctx->new PosterRenderer());
    }

    @Override public void render(PosterEntity block,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        pose.pushPose();
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.YP.rotationDegrees(-block.getBlockState().getValue(WantedPosterBlock.FACING).toYRot()));
        pose.translate(0,0,-.474);
        pose.scale(.6875f/192,-.9375f/256,.9375f/256);
        pose.translate(-96,-128,0);
        quad(pose,buffers,PAPER,0,0,192,256,0,0,0,1,1,light);
        var notice=block.notice();
        if(notice!=null){
            var mc=Minecraft.getInstance();
            var info=mc.getConnection()==null?null:mc.getConnection().getPlayerInfo(notice.subject());
            var skin=info!=null?info.getSkin():notice.portrait()!=null?
                mc.getSkinManager().getInsecureSkin(notice.portrait().gameProfile()):DefaultPlayerSkin.get(notice.subject());
            ResourceLocation image=skin.texture();
            // The broadside uses the actual face and hat overlay and a cropped shoulder portrait.
            region(pose,buffers,image,52,146,88,31,.12f,20,20,8,4,light);
            region(pose,buffers,image,32,146,21,31,.13f,44,20,4,5,light);
            region(pose,buffers,image,139,146,21,31,.13f,36,52,4,5,light);
            region(pose,buffers,image,61,79,70,70,.20f,8,8,8,8,light);
            region(pose,buffers,image,60,78,72,72,.25f,40,8,8,8,light);
            center(pose,buffers,notice.name(),96,184,158,1.35f,INK,light);
            int stars=Math.clamp(notice.stars(),1,5);
            for(int i=0;i<stars;i++){
                float x=96+(i-(stars-1)/2f)*13-5;
                quad(pose,buffers,STAR,x,198,10,10,.5f,0,0,1,1,light);
            }
            center(pose,buffers,Money.formatEnglish(notice.reward()),96,229,159,1.75f,INK,light);
            if(!notice.hunter().isEmpty()){
                pose.pushPose();pose.translate(96,148,.7);pose.mulPose(Axis.ZP.rotationDegrees(-9));
                quad(pose,buffers,STAMP,-62,-21,124,44,.1f,0,0,1,1,light);
                center(pose,buffers,"by "+notice.hunter(),0,6,109,1,RED,light);
                pose.popPose();
            } else if(notice.closed()){
                center(pose,buffers,"CASE CLOSED",96,163,137,1.35f,RED,light);
            }
        }
        pose.popPose();
    }

    private static void center(PoseStack pose,MultiBufferSource buffers,String text,float x,float y,float max,float preferred,int colour,int light){
        Font font=Minecraft.getInstance().font;
        int width=font.width(text);
        if(width==0)return;
        float scale=Math.min(preferred,max/width);
        pose.pushPose();pose.translate(x,y,1.1);pose.scale(scale,scale,scale);
        font.drawInBatch(text,-width/2f,0,colour,false,pose.last().pose(),buffers,Font.DisplayMode.POLYGON_OFFSET,0,light);
        pose.popPose();
    }
    private static void region(PoseStack pose,MultiBufferSource buf,ResourceLocation image,float x,float y,float w,float h,float z,int u,int v,int tw,int th,int light){
        quad(pose,buf,image,x,y,w,h,z,u/64f,v/64f,(u+tw)/64f,(v+th)/64f,light);
    }
    private static void quad(PoseStack p,MultiBufferSource b,ResourceLocation image,float x,float y,float w,float h,float z,float u,float v,float u1,float v1,int light){
        VertexConsumer out=b.getBuffer(RenderType.entityCutoutNoCull(image));
        vertex(out,p,x,y,z,u,v,light);vertex(out,p,x,y+h,z,u,v1,light);
        vertex(out,p,x+w,y+h,z,u1,v1,light);vertex(out,p,x+w,y,z,u1,v,light);
    }
    private static void vertex(VertexConsumer out,PoseStack p,float x,float y,float z,float u,float v,int light){
        out.addVertex(p.last(),x,y,z).setColor(-1).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p.last(),0,0,1);
    }
}
