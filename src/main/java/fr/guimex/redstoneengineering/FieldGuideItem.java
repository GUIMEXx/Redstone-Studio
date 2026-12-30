package fr.guimex.redstoneengineering;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.NonNull;

/** Le livre ne contient aucune donnée du monde et ne déclenche aucune action serveur. */
public final class FieldGuideItem {
    private static final @NonNull ResourceKey<Item> KEY=ResourceKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath("redstoneengineering","guide"));
    public static final @NonNull Item ITEM=new Item(new Item.Properties().setId(KEY).stacksTo(1));

    private FieldGuideItem() {}

    static void register() {
        Registry.<Item,Item>register(BuiltInRegistries.ITEM,KEY,ITEM);
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                Identifier.withDefaultNamespace("redstone_blocks"))).register(output -> output.prepend(ITEM));
    }
}
