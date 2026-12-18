package org.yfao.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.yfao.block.CocoonFeed;
import org.yfao.block.CocoonSignBlock;
import org.yfao.block.CocoonSignEntity;
import org.yfao.block.StrawFriendBlock;
import org.yfao.block.StrawFriendEntity;
import org.yfao.wol;

public final class CocoonSigns {
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, wol.MODID);
    public static final DeferredBlock<CocoonSignBlock> SIGN = wol.BLOCKS.registerBlock("cocoon_sign",
            CocoonSignBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(1.0F).sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.DESTROY));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CocoonSignEntity>> BOARD =
            ENTITIES.register("cocoon_sign", () -> BlockEntityType.Builder.of(CocoonSignEntity::new, SIGN.get()).build(null));

    public static final DeferredBlock<StrawFriendBlock> FRIEND = wol.BLOCKS.registerBlock("straw_friend",
            StrawFriendBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .strength(0.8F).sound(SoundType.GRASS).noOcclusion().pushReaction(PushReaction.DESTROY));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StrawFriendEntity>> FRIEND_ANCHOR =
            ENTITIES.register("straw_friend", () -> BlockEntityType.Builder.of(StrawFriendEntity::new, FRIEND.get()).build(null));

    private CocoonSigns() {}

    /** 与入口的方块注册共用模组总线。 */
    public static void register(IEventBus bus) {
        wol.ITEMS.registerSimpleBlockItem(FRIEND);
        ENTITIES.register(bus);
        CocoonFeed.register(bus);
    }
}
