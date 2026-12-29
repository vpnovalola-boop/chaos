package com.chaosweaver;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(ChaosWeaver.ID)
public class ChaosWeaver {
    public static final String ID = "chaosweaver";

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, ID);
    static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);

    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> CHAOS_MATERIAL = MATERIALS.register("chaos", () -> {
        Map<ArmorItem.Type, Integer> defense = new EnumMap<>(ArmorItem.Type.class);
        for (ArmorItem.Type type : ArmorItem.Type.values()) defense.put(type, 3);
        return new ArmorMaterial(defense, 20, SoundEvents.ARMOR_EQUIP_GOLD,
                () -> Ingredient.of(Items.AMETHYST_SHARD),
                List.of(new ArmorMaterial.Layer(rl("chaos"))), 2.0F, 0.0F);
    });

    public static final DeferredItem<Item> DIADEM = ITEMS.register("chaos_diadem", () -> new ArmorItem(
            CHAOS_MATERIAL, ArmorItem.Type.HELMET,
            new Item.Properties().durability(ArmorItem.Type.HELMET.getDurability(37)).fireResistant()));

    public static final DeferredHolder<SoundEvent, SoundEvent> S_BOLT = sound("bolt");
    public static final DeferredHolder<SoundEvent, SoundEvent> S_GRIP = sound("grip");
    public static final DeferredHolder<SoundEvent, SoundEvent> S_MIND = sound("mind");
    public static final DeferredHolder<SoundEvent, SoundEvent> S_BLINK = sound("blink");
    public static final DeferredHolder<SoundEvent, SoundEvent> S_SHIELD = sound("shield");
    public static final DeferredHolder<SoundEvent, SoundEvent> S_WAVE = sound("wave");

    public ChaosWeaver(IEventBus bus) {
        MATERIALS.register(bus);
        ITEMS.register(bus);
        SOUNDS.register(bus);
        bus.addListener(Net::register);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) e.accept(DIADEM.get());
        });
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(rl(name)));
    }

    public static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
