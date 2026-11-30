package pt.realmbarber.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import pt.realmbarber.Hair;
import pt.realmbarber.RealmBarber;

final class CutAudio {
    private static final int PASS_TICKS = 5;
    private Motor motor;
    private SoundEvent lastPass;
    private int lastTick;

    void select(String tool) {
        SoundEvent idle = switch (tool) {
            case "hair_clipper" -> RealmBarber.CLIPPER_IDLE.get();
            case "detail_trimmer" -> RealmBarber.TRIMMER_IDLE.get();
            default -> null;
        };
        if (motor != null && idle == motor.event) return;
        if (motor != null) {
            motor.halt();
            motor = null;
        }
        if (idle != null) {
            motor = new Motor(idle);
            Minecraft.getInstance().getSoundManager().play(motor);
        }
    }

    void contact(LocalPlayer player, Hair.Stroke op) {
        SoundEvent pass = switch (op) {
            case CLIP, BLEND -> RealmBarber.CLIPPER_SOUND.get();
            case DETAIL, STENCIL -> RealmBarber.TRIMMER_SOUND.get();
            case SHEAR -> RealmBarber.SHEAR_SOUND.get();
            case RAZOR -> RealmBarber.RAZOR_SOUND.get();
            case GROW -> SoundEvents.BOTTLE_FILL;
            default -> null;
        };
        if (pass == null || pass == lastPass && player.tickCount - lastTick < PASS_TICKS) return;
        lastPass = pass;
        lastTick = player.tickCount;
        if (motor != null && (op == Hair.Stroke.CLIP || op == Hair.Stroke.BLEND
                || op == Hair.Stroke.DETAIL || op == Hair.Stroke.STENCIL))
            motor.contactTicks = PASS_TICKS;
        player.playSound(pass, op == Hair.Stroke.GROW ? .13f : .65f,
                op == Hair.Stroke.GROW ? 1.55f : 1f);
    }

    private static final class Motor extends AbstractTickableSoundInstance {
        private static final float IDLE_VOLUME = .25f, CONTACT_VOLUME = .055f;
        final SoundEvent event;
        int contactTicks;

        Motor(SoundEvent event) {
            super(event, SoundSource.PLAYERS, RandomSource.create());
            this.event = event;
            looping = true;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = IDLE_VOLUME;
        }

        @Override
        public void tick() {
            float target = contactTicks > 0 ? CONTACT_VOLUME : IDLE_VOLUME;
            if (contactTicks > 0) contactTicks--;
            volume += (target - volume) * .75f;
        }

        void halt() {
            stop();
            Minecraft.getInstance().getSoundManager().stop(this);
        }
    }
}
