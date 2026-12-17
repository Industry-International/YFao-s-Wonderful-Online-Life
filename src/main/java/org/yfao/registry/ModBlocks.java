package org.yfao.registry;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import org.yfao.block.EchoRockBlock;
import org.yfao.wol;

public final class ModBlocks {
    public static final DeferredBlock<EchoRockBlock> ECHO_ROCK = wol.BLOCKS.register("echo_rock",
            () -> new EchoRockBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_BROWN).sound(SoundType.STONE)
                    .strength(1.5F).noOcclusion().noCollission()
                    .lightLevel(state -> state.getValue(EchoRockBlock.LIT) ? 12 : 0)));

    public static final DeferredItem<BlockItem> ECHO_ROCK_ITEM =
            wol.ITEMS.registerSimpleBlockItem(ECHO_ROCK);

    private ModBlocks() {}

    public static void init() {}
}
