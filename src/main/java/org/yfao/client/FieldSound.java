package org.yfao.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.yfao.wol;

/** 一个本地声部对应一个播放实例。近水声由岸距控制增益，避免叠加原版距离衰减。 */
final class FieldSound extends AbstractTickableSoundInstance {
    private float target;
    private float step;

    private FieldSound(String name, boolean loop, float gain, Vec3 position) {
        super(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(
                wol.MODID, "cocoon." + name)), SoundSource.AMBIENT, RandomSource.create());
        looping = loop;
        relative = position == null;
        attenuation = loop ? Attenuation.NONE : Attenuation.LINEAR;
        move(position);
        volume = loop ? Math.min(gain, 0.004F) : gain;
        fade(gain, 24);
    }

    static FieldSound call(SoundManager sounds, String name, float gain, Vec3 position) {
        FieldSound voice = new FieldSound(name, false, gain, position);
        sounds.play(voice);
        return voice;
    }

    static FieldSound mix(SoundManager sounds, FieldSound voice, String name, float gain, Vec3 position) {
        if (voice != null && (voice.isStopped() || !sounds.isActive(voice))) voice = null;
        if (gain < 0.002F) gain = 0;
        if (voice == null) {
            if (gain == 0) return null;
            voice = new FieldSound(name, true, gain, position);
            sounds.play(voice);
        } else {
            voice.move(position);
            voice.fade(gain, 20);
        }
        return voice;
    }

    private void move(Vec3 position) {
        if (position != null) {
            x = position.x;
            y = position.y;
            z = position.z;
        }
    }

    void fade(float gain, int ticks) {
        if (target == gain && step > 0) return;
        target = gain;
        step = Math.max(0.0001F, Math.abs(target - volume) / ticks);
    }

    void end(SoundManager sounds) {
        stop();
        sounds.stop(this);
    }

    @Override
    public void tick() {
        if (volume < target) volume = Math.min(target, volume + step);
        else volume = Math.max(target, volume - step);
        if (volume <= 0) stop();
    }
}
