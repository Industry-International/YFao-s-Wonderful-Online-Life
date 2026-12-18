package org.yfao.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.yfao.wol;
import org.yfao.worldgen.CocoonWorldgen;

/** 方晶离开瓣尖后减速、短暂停留，再缩成一个点。 */
@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class QuantumMote extends TextureSheetParticle {
    private QuantumMote(ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
        super(level, x, y, z);
        xd = vx;
        yd = vy;
        zd = vz;
        friction = 0.98F;
        lifetime = 36 + random.nextInt(7);
        quadSize = 0.055F + random.nextFloat() * 0.02F;
        hasPhysics = false;
    }

    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(CocoonWorldgen.QUANTUM_MOTE.get(), sprites -> (type, level, x, y, z, vx, vy, vz) -> {
            QuantumMote mote = new QuantumMote(level, x, y, z, vx, vy, vz);
            mote.pickSprite(sprites);
            return mote;
        });
    }

    @Override
    public void tick() {
        super.tick();
        if (age == 26) {
            xd = yd = zd = 0;
        }
    }

    @Override
    public float getQuadSize(float partialTick) {
        return quadSize * Mth.clamp((lifetime - age - partialTick) / 9, 0, 1);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
