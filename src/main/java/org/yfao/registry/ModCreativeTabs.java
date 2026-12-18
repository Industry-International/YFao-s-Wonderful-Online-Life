package org.yfao.registry;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.yfao.message.GroundMessages;
import org.yfao.worldgen.CocoonWorldgen;

/** 专页按玩法排列，原版分类按用途排列。同一份清单同时维护两处位置。 */
public final class ModCreativeTabs {
    private record Entry(Supplier<? extends ItemLike> item, ResourceKey<CreativeModeTab> tab, Item after) {}

    private static final List<Entry> CONTENTS = List.of(
            new Entry(CocoonWorldgen.TALL_WHEAT, CreativeModeTabs.NATURAL_BLOCKS, Items.TALL_GRASS),
            new Entry(CocoonWorldgen.SHEAF, CreativeModeTabs.NATURAL_BLOCKS, Items.HAY_BLOCK),
            new Entry(CocoonSigns.SIGN, CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.WARPED_HANGING_SIGN),
            new Entry(CocoonSigns.FRIEND, CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.ARMOR_STAND),
            new Entry(CocoonWorldgen.FLOWER, CreativeModeTabs.NATURAL_BLOCKS, Items.CORNFLOWER),
            new Entry(ModBlocks.ECHO_ROCK_ITEM, CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.JUKEBOX),
            new Entry(EchoStoneRegistry.ITEM, CreativeModeTabs.TOOLS_AND_UTILITIES, Items.WIND_CHARGE),
            new Entry(GroundMessages.STYLUS, CreativeModeTabs.TOOLS_AND_UTILITIES, Items.WRITABLE_BOOK));

    private ModCreativeTabs() {}

    /** 图标仅使用独立的指路牌副本，栏内和手持的指路牌仍用原模型。 */
    public static ItemStack icon() {
        ItemStack icon = new ItemStack(CocoonSigns.SIGN.get());
        icon.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(220032));
        return icon;
    }

    /** 重建专页时再解析注册对象，保留各物品的默认物品栈。 */
    public static void displayItems(CreativeModeTab.ItemDisplayParameters parameters, CreativeModeTab.Output output) {
        for (Entry entry : CONTENTS) {
            output.accept(entry.item().get());
        }
    }

    /** 模组专页负责搜索收录；其他模组移走相邻物品时，仍在原版分类末尾显示。 */
    public static void addToVanilla(BuildCreativeModeTabContentsEvent event) {
        for (Entry entry : CONTENTS) {
            if (event.getTabKey() != entry.tab()) continue;

            ItemStack item = new ItemStack(entry.item().get());
            if (event.getParentEntries().contains(item)) continue;

            ItemStack anchor = new ItemStack(entry.after());
            if (event.getParentEntries().contains(anchor)) {
                event.insertAfter(anchor, item, CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
            } else {
                event.accept(item, CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
            }
        }
    }
}
