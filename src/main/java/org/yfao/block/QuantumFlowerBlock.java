package org.yfao.block;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.yfao.worldgen.CocoonWorldgen;

/** 勿荐我。移栽保留外观，净区属于林泉地形。 */
public final class QuantumFlowerBlock extends BushBlock {
    private static final MapCodec<QuantumFlowerBlock> CODEC = simpleCodec(QuantumFlowerBlock::new);
    private static final VoxelShape SHAPE = box(3, 0, 3, 13, 14, 13);

    public QuantumFlowerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<QuantumFlowerBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".paid").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(getDescriptionId() + ".organic").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(8) != 0) return;
        int count = random.nextInt(8) == 0 ? 2 : 1;
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double x = Math.cos(angle);
            double z = Math.sin(angle);
            level.addParticle(CocoonWorldgen.QUANTUM_MOTE.get(),
                    pos.getX() + 0.5 + x * 0.24, pos.getY() + 0.72, pos.getZ() + 0.5 + z * 0.24,
                    x * 0.01, 0.024, z * 0.01);
        }
    }
}
