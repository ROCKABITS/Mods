package pt.realmfitness.client;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import pt.realmfitness.FitnessNetwork;
import pt.realmfitness.RecoveryView;

@Mod.EventBusSubscriber(modid="realmfitness",value=Dist.CLIENT)
public final class FitnessClient {
    public static final KeyMapping KEY=new KeyMapping("key.realmfitness.profile",GLFW.GLFW_KEY_K,"key.categories.realmfitness");
    private FitnessClient(){}
    public static void receive(String json){
        JsonObject d=JsonParser.parseString(json).getAsJsonObject();var mc=Minecraft.getInstance();
        switch(str(d,"type")){
            case "profile" -> {
                RecoveryView.update(d);
                if(TrainingHud.active()!=null)return;
                if(mc.screen instanceof AthleteScreen screen)screen.accept(d);
                else if(mc.screen instanceof RoutineEditorScreen editor)editor.accept(d);
                else if(d.get("open").getAsBoolean())mc.setScreen(new AthleteScreen(d));
            }
            case "game" -> {
                if(TrainingHud.active()!=null)TrainingHud.active().accept(d);
                else if(d.get("open").getAsBoolean()){
                    if(mc.screen instanceof AthleteScreen||mc.screen instanceof RoutineEditorScreen)mc.setScreen(null);
                    TrainingHud.start(d);
                }
            }
            case "cancel" -> {TrainingHud.clear();}
            case "done" -> {RecoveryView.update(d);TrainingHud.finish(d);}
            case "recovery" -> RecoveryView.update(d);
            default -> {}
        }
    }
    public static String str(JsonObject d,String key){return d.has(key)&&!d.get(key).isJsonNull()?d.get(key).getAsString():"";}
    public static int num(JsonObject d,String key){return d.has(key)?d.get(key).getAsInt():0;}
    public static long time(JsonObject d,String key){return d.has(key)?d.get(key).getAsLong():0;}
    public static JsonArray array(JsonObject d,String key){return d.has(key)?d.getAsJsonArray(key):new JsonArray();}
    @SubscribeEvent public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event){if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;var mc=Minecraft.getInstance();while(KEY.consumeClick())if(mc.player!=null&&TrainingHud.active()==null)FitnessNetwork.request("open",Map.of());}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){TrainingHud.clear();RecoveryView.clear();}
    @Mod.EventBusSubscriber(modid="realmfitness",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void models(net.minecraftforge.client.event.ModelEvent.RegisterAdditional e){
            e.register(GymMountRenderer.model(pt.realmfitness.domain.Exercise.LEG_PRESS,"sled"));
            for(var group:java.util.List.of("stack","front_cable","stack_cable","clip","rope_left","rope_right"))
                e.register(GymMountRenderer.model(pt.realmfitness.domain.Exercise.TRICEPS,group));
            e.register(GymMountRenderer.model(pt.realmfitness.domain.Exercise.BOX,"bag"));e.register(GymMountRenderer.model(pt.realmfitness.domain.Exercise.RUN,"belt"));e.register(GymMountRenderer.model(pt.realmfitness.domain.Exercise.BENCH,"bar"));e.register(GymMountRenderer.model(pt.realmfitness.domain.Exercise.SQUAT,"bar"));for(var group:java.util.List.of("seat","handle","cable","flywheel"))e.register(GymMountRenderer.model(pt.realmfitness.domain.Exercise.ROW,group));
        }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e){e.register(KEY);}
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){e.registerBlockEntityRenderer(pt.realmfitness.FitnessMod.BOARD_ENTITY.get(),RecordBoardRenderer::new);e.registerEntityRenderer(pt.realmfitness.FitnessMod.MOUNT.get(),GymMountRenderer::new);}
    }
}
