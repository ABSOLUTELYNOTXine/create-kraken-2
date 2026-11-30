package dev.ryanhcode.createkraken.registry;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Optional;

@EventBusSubscriber(modid = CreateKraken.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class KrakenItems {
    private static final double DEBUG_TOOL_REACH = 6.0;

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, CreateKraken.MOD_ID);

    public static final DeferredHolder<Item, Item> DEBUG_STICK = ITEMS.register(
            "debug_stick",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)) {
                @Override
                public boolean isFoil(final ItemStack stack) {
                    return true;
                }

                @Override
                public InteractionResultHolder<ItemStack> use(
                        final Level level,
                        final Player player,
                        final InteractionHand hand
                ) {
                    final ItemStack stack = player.getItemInHand(hand);
                    final Vec3 start = player.getEyePosition();
                    final Vec3 end = start.add(player.getLookAngle().scale(DEBUG_TOOL_REACH));
                    final AABB searchBounds = new AABB(start, end).inflate(1.0);

                    TentacleEntity closestTentacle = null;
                    SegmentCollisionRig.WorldHitboxHit closestHit = null;

                    for (final TentacleEntity tentacle : level.getEntitiesOfClass(
                            TentacleEntity.class,
                            searchBounds,
                            Entity -> Entity.isAlive()
                    )) {
                        final Optional<SegmentCollisionRig.WorldHitboxHit> hit =
                                tentacle.findDebugToolHit(start, end);
                        if (hit.isPresent()
                                && (closestHit == null || hit.get().distance() < closestHit.distance())) {
                            closestTentacle = tentacle;
                            closestHit = hit.get();
                        }
                    }

                    if (closestTentacle == null || closestHit == null) {
                        return InteractionResultHolder.pass(stack);
                    }

                    if (!level.isClientSide) {
                        closestTentacle.applyDebugToolImpulse(player, closestHit);
                    }

                    return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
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
