package dev.ryanhcode.createkraken.registry;

import dev.ryanhcode.createkraken.CreateKraken;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@EventBusSubscriber(modid = CreateKraken.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class KrakenItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, CreateKraken.MOD_ID);

    public static final DeferredHolder<Item, Item> DEBUG_STICK = ITEMS.register(
            "debug_stick",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)) {
                @Override
                public boolean isFoil(final ItemStack stack) {
                    return true;
                }
            }
    );

    private KrakenItems() {
    }

    @SubscribeEvent
    public static void addToCreativeTab(final BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(DEBUG_STICK.get());
        }
    }
}
