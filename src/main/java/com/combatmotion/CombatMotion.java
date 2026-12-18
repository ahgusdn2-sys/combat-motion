package com.combatmotion;

import com.mojang.logging.LogUtils;
import com.combatmotion.item.CombatItems;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(CombatMotion.MODID)
public class CombatMotion {
    public static final String MODID = "combat_motion";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CombatMotion(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SYNCED, CombatConfig.SPEC);
        CombatItems.register(modBus);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
