package com.chronorift.item.custom;

import com.chronorift.item.ModItems;
import com.chronorift.time.ChronoManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class ChronoShardItem extends Item {
    public ChronoShardItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
           serverPlayer.getCooldowns().removeCooldown(serverPlayer.getCooldowns().getCooldownGroup(ModItems.RIFT_CLOCK.getDefaultInstance()));
            serverPlayer.addEffect(new MobEffectInstance(MobEffects.SPEED, 120, 2));
            serverPlayer.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 120, 1));
            ChronoManager.reduceInstability(serverPlayer, 50);

            serverLevel.sendParticles(
                    ParticleTypes.END_ROD,
                    serverPlayer.getX(),
                    serverPlayer.getY() + 1.0,
                    serverPlayer.getZ(),
                    28,
                    0.6,
                    0.8,
                    0.6,
                    0.08
            );
            serverLevel.playSound(
                    null,
                    serverPlayer.getX(),
                    serverPlayer.getY(),
                    serverPlayer.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS,
                    1.0F,
                    1.35F
            );

            serverPlayer.sendOverlayMessage(
                    Component.translatable("message.chronorift.shard_used").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
            );

            if (!serverPlayer.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
