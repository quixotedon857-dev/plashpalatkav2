package com.example.plashpalatka;

import java.util.List;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import com.example.plashpalatka.client.PlashPalatkaModel;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Dyeable like leather armor: put it in a crafting grid with any dyes, wash the colour off in a water cauldron. */
public class PlashPalatkaItem extends ArmorItem implements DyeableLeatherItem {

    /** The standard-issue olive-khaki, used while the cape is undyed. */
    public static final int DEFAULT_COLOR = 0x6B6E58;

    public PlashPalatkaItem(Properties properties) {
        super(PlashArmorMaterial.INSTANCE, ArmorItem.Type.CHESTPLATE, properties);
    }

    @Override
    public int getColor(ItemStack stack) {
        CompoundTag display = stack.getTagElement("display");
        return display != null && display.contains("color", 99) ? display.getInt("color") : DEFAULT_COLOR;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item." + PlashPalatkaMod.MODID + ".plash_palatka.lore")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    /** Points the armor renderer at our own worn texture instead of the vanilla "<material>_layer_1" path. */
    @Override
    public @Nullable String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        if ("overlay".equals(type)) {
            // dyeable armor is drawn twice (tinted base, then an untinted overlay); we have nothing for the overlay pass
            return PlashPalatkaMod.MODID + ":textures/models/armor/plash_palatka_overlay.png";
        }
        return PlashPalatkaMod.MODID + ":textures/models/armor/plash_palatka.png";
    }

    /** Swaps the vanilla humanoid armor model for the full poncho model (client only). */
    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity, ItemStack stack,
                                                          EquipmentSlot slot, HumanoidModel<?> original) {
                PlashPalatkaModel<LivingEntity> model = PlashPalatkaModel.getInstance();
                if (model == null) {
                    return original;
                }
                model.prepare(entity, Minecraft.getInstance().getFrameTime());
                return model;
            }
        });
    }
}
