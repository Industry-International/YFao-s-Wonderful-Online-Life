package org.yfao.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.yfao.entity.ThrownEchoStone;
import org.yfao.item.EchoStoneItem;
import org.yfao.wol;

public final class EchoStoneRegistry {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, wol.MODID);
    public static final DeferredItem<EchoStoneItem> ITEM = wol.ITEMS.register("echo_stone",
            () -> new EchoStoneItem(new Item.Properties().stacksTo(16)));
    public static final DeferredHolder<EntityType<?>, EntityType<ThrownEchoStone>> PROJECTILE =
            ENTITIES.register("echo_stone", () -> EntityType.Builder
                    .<ThrownEchoStone>of(ThrownEchoStone::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10)
                    .build(wol.MODID + ":echo_stone"));

    private EchoStoneRegistry() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
    }
}
