package com.combatmotion.item;

import com.combatmotion.CombatMotion;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@EventBusSubscriber(modid = CombatMotion.MODID)
public final class CombatItems {
    /**
     * Every item that uses a combat moveset. The client checks this tag before taking over the attack
     * button, so a modpack that adds a moveset for new weapons should add their tag here as well.
     */
    public static final TagKey<Item> COMBAT_WEAPONS = TagKey.create(Registries.ITEM, CombatMotion.id("combat_weapons"));

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CombatMotion.MODID);

    // Great swords hit harder and swing slower than the sword of the same material.
    public static final DeferredItem<Item> IRON_GREAT_SWORD = ITEMS.registerItem("iron_great_sword",
            p -> new Item(p.sword(ToolMaterial.IRON, 6.0f, -3.2f)));
    public static final DeferredItem<Item> DIAMOND_GREAT_SWORD = ITEMS.registerItem("diamond_great_sword",
            p -> new Item(p.sword(ToolMaterial.DIAMOND, 6.0f, -3.2f)));
    public static final DeferredItem<Item> NETHERITE_GREAT_SWORD = ITEMS.registerItem("netherite_great_sword",
            p -> new Item(p.sword(ToolMaterial.NETHERITE, 6.0f, -3.2f).fireResistant()));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    @SubscribeEvent
    static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.COMBAT)) {
            event.accept(IRON_GREAT_SWORD.get());
            event.accept(DIAMOND_GREAT_SWORD.get());
            event.accept(NETHERITE_GREAT_SWORD.get());
        }
    }

    private CombatItems() {}
}
