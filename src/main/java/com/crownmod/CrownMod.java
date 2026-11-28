package com.crownmod;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.DamageResistantComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.EnderChestInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.equipment.ArmorMaterial;
import net.minecraft.item.equipment.EquipmentAssetKeys;
import net.minecraft.item.equipment.EquipmentType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.Unit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CrownMod implements ModInitializer {
    public static final String MOD_ID = "crownmod";

    public static Item CROWN;

    /**
     * Netherite stats (armor, toughness, knockback resistance) but the GOLD equipment asset,
     * so it is rendered on the player like a golden helmet.
     */
    public static final ArmorMaterial CROWN_MATERIAL = new ArmorMaterial(
            37,
            Map.of(
                    EquipmentType.BOOTS, 3,
                    EquipmentType.LEGGINGS, 6,
                    EquipmentType.CHESTPLATE, 8,
                    EquipmentType.HELMET, 3,
                    EquipmentType.BODY, 11
            ),
            15,
            SoundEvents.ITEM_ARMOR_EQUIP_NETHERITE,
            3.0F,
            0.1F,
            ItemTags.REPAIRS_NETHERITE_ARMOR,
            EquipmentAssetKeys.GOLD
    );

    @Override
    public void onInitialize() {
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, Identifier.of(MOD_ID, "crown"));

        // Damage types the dropped crown is immune to (data/crownmod/tags/damage_type/crown_immune.json)
        TagKey<DamageType> immune = TagKey.of(RegistryKeys.DAMAGE_TYPE, Identifier.of(MOD_ID, "crown_immune"));

        CROWN = Registry.register(Registries.ITEM, key,
                new Item(new Item.Settings()
                        .registryKey(key)
                        .armor(CROWN_MATERIAL, EquipmentType.HELMET)
                        .component(DataComponentTypes.UNBREAKABLE, Unit.INSTANCE)
                        .component(DataComponentTypes.DAMAGE_RESISTANT, new DamageResistantComponent(immune))));

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> entries.add(CROWN));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                tickPlayer(player);
            }
        });
    }

    private static void tickPlayer(ServerPlayerEntity player) {
        boolean hasCrown = false;
        PlayerInventory inv = player.getInventory();

        // 1) Inventory scan: ensure Protection IV, and pull crowns out of bundles
        List<ItemStack> evicted = new ArrayList<>();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isEmpty()) continue;

            if (stack.isOf(CROWN)) {
                hasCrown = true;
                ensureProtection(player, stack);
                continue;
            }

            BundleContentsComponent bundle = stack.get(DataComponentTypes.BUNDLE_CONTENTS);
            if (bundle != null) {
                List<ItemStack> kept = new ArrayList<>();
                boolean found = false;
                for (ItemStack inside : bundle.iterate()) {
                    if (inside.isOf(CROWN)) {
                        evicted.add(inside.copy());
                        found = true;
                    } else {
                        kept.add(inside.copy());
                    }
                }
                if (found) {
                    stack.set(DataComponentTypes.BUNDLE_CONTENTS, new BundleContentsComponent(kept));
                }
            }
        }

        // 2) Ender chest: a crown is never allowed in there, send it back to the player
        EnderChestInventory ender = player.getEnderChestInventory();
        for (int i = 0; i < ender.size(); i++) {
            if (ender.getStack(i).isOf(CROWN)) {
                evicted.add(ender.removeStack(i));
            }
        }

        for (ItemStack crown : evicted) {
            hasCrown = true;
            inv.offerOrDrop(crown);
        }

        // 3) Glowing for anyone who has the crown on them (short duration so it fades right after losing it)
        if (hasCrown) {
            StatusEffectInstance glow = player.getStatusEffect(StatusEffects.GLOWING);
            if (glow == null || glow.getDuration() <= 10) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 40, 0, true, false, true));
            }
        }

        // 4) Speed II while worn
        if (player.getEquippedStack(EquipmentSlot.HEAD).isOf(CROWN)) {
            StatusEffectInstance speed = player.getStatusEffect(StatusEffects.SPEED);
            if (speed == null || speed.getAmplifier() < 1 || speed.getDuration() <= 10) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 40, 1, true, false, true));
            }
        }
    }

    private static void ensureProtection(ServerPlayerEntity player, ItemStack stack) {
        if (stack.getEnchantments().isEmpty()) {
            RegistryEntry<Enchantment> protection = player.getRegistryManager()
                    .getOrThrow(RegistryKeys.ENCHANTMENT)
                    .getOrThrow(Enchantments.PROTECTION);
            stack.addEnchantment(protection, 4);
        }
    }
}
