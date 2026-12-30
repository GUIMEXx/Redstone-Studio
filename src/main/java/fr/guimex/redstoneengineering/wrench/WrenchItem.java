package fr.guimex.redstoneengineering.wrench;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.NonNull;

import java.util.List;

/** Le catalogue est également la liste des composants autorisés par le serveur. */
public final class WrenchItem {
    private static final @NonNull ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath("redstoneengineering", "multicle"));
    public static final @NonNull Item ITEM = new Item(new Item.Properties().setId(KEY).stacksTo(1));
    public static final List<Item> PARTS = List.<Item>of(Items.REDSTONE, Items.REDSTONE_TORCH,
            Items.REPEATER, Items.COMPARATOR, Items.REDSTONE_BLOCK, Items.LEVER,
            Items.STONE_BUTTON, Items.STONE_PRESSURE_PLATE, Items.OBSERVER, Items.PISTON,
            Items.STICKY_PISTON, Items.REDSTONE_LAMP, Items.TARGET, Items.DAYLIGHT_DETECTOR,
            Items.TRIPWIRE_HOOK, Items.OAK_BUTTON, Items.OAK_PRESSURE_PLATE);

    private WrenchItem() {}

    public static void register() {
        Registry.<Item, Item>register(BuiltInRegistries.ITEM, KEY, ITEM);
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                Identifier.withDefaultNamespace("redstone_blocks"))).register(output -> output.prepend(ITEM));
    }
}
