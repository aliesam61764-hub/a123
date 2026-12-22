package com.chronorift.time;

import com.chronorift.item.ModItems;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class ChronoManager {
    public enum Mode {
        FREEZE("mode.chronorift.freeze", ChatFormatting.AQUA),
        REWIND("mode.chronorift.rewind", ChatFormatting.LIGHT_PURPLE),
        OVERDRIVE("mode.chronorift.overdrive", ChatFormatting.GOLD);

        public final String translationKey;
        public final ChatFormatting color;

        Mode(String translationKey, ChatFormatting color) {
            this.translationKey = translationKey;
            this.color = color;
        }

        public Mode next() {
            Mode[] values = values();
            return values[(this.ordinal() + 1) % values.length];
        }
    }

    private record Snapshot(double x, double y, double z, float yaw, float pitch, float health) {}

    private record FrozenEntity(ServerLevel level, int ticksLeft) {}

    private static final int MAX_SNAPSHOTS = 20; // 20 snapshots * 5 ticks = 5 seconds
    private static final double FREEZE_RADIUS = 20.0;
    private static final int FREEZE_DURATION_TICKS = 200; // 10 seconds

    private static final Map<UUID, Mode> PLAYER_MODES = new HashMap<>();
    private static final Map<UUID, Deque<Snapshot>> PLAYER_HISTORY = new HashMap<>();
    private static final Map<UUID, Integer> PLAYER_INSTABILITY = new HashMap<>();
    private static final Map<UUID, FrozenEntity> FROZEN_ENTITIES = new HashMap<>();
    private static int tickCounter = 0;

    public static Mode getMode(ServerPlayer player) {
        return PLAYER_MODES.getOrDefault(player.getUUID(), Mode.FREEZE);
    }

    public static void cycleMode(ServerPlayer player) {
        Mode next = getMode(player).next();
        PLAYER_MODES.put(player.getUUID(), next);
        int instability = PLAYER_INSTABILITY.getOrDefault(player.getUUID(), 0);
        player.sendOverlayMessage(
                Component.translatable("message.chronorift.mode_switch",
                        Component.translatable(next.translationKey).withStyle(next.color, ChatFormatting.BOLD),
                        instability)
        );
        player.level().playSound(
                null,
                player.getX(),
                player.getY(),
                player.getZ(),
                SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS,
                0.8F,
                1.2F + next.ordinal() * 0.25F
        );
    }

    public static void reduceInstability(ServerPlayer player, int amount) {
        UUID id = player.getUUID();
        int current = PLAYER_INSTABILITY.getOrDefault(id, 0);
        PLAYER_INSTABILITY.put(id, Math.max(0, current - amount));
    }

    public static void activateMode(ServerLevel level, ServerPlayer player, ItemStack stack) {
        if (player.getCooldowns().isOnCooldown(stack)) {
            return;
        }

        Mode mode = getMode(player);
        switch (mode) {
            case FREEZE -> activateFreeze(level, player);
            case REWIND -> activateRewind(level, player);
            case OVERDRIVE -> activateOverdrive(level, player);
        }

        player.getCooldowns().addCooldown(stack, 40);
        addInstability(level, player, 35);
    }

    private static void activateFreeze(ServerLevel level, ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(FREEZE_RADIUS);
        List<Entity> targets = level.getEntities(player, box, e -> (e instanceof LivingEntity && !(e instanceof ServerPlayer)) || e instanceof Projectile);

        int count = 0;
        for (Entity entity : targets) {
            entity.setNoGravity(true);
            entity.setDeltaMovement(Vec3.ZERO);
            if (entity instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FREEZE_DURATION_TICKS, 255, false, false, true));
                living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, FREEZE_DURATION_TICKS, 255, false, false, true));
                living.addEffect(new MobEffectInstance(MobEffects.GLOWING, FREEZE_DURATION_TICKS, 0, false, false, false));
            }
            FROZEN_ENTITIES.put(entity.getUUID(), new FrozenEntity(level, FREEZE_DURATION_TICKS));
            count++;
        }

        // Visual ring of time particles
        for (int i = 0; i < 48; i++) {
            double angle = (Math.PI * 2.0 * i) / 48.0;
            double px = player.getX() + Math.cos(angle) * 5.0;
            double pz = player.getZ() + Math.sin(angle) * 5.0;
            level.sendParticles(ParticleTypes.END_ROD, px, player.getY() + 1.0, pz, 1, 0.05, 0.4, 0.05, 0.02);
            level.sendParticles(ParticleTypes.PORTAL, px, player.getY() + 1.0, pz, 2, 0.1, 0.6, 0.1, 0.05);
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2F, 0.65F);
        player.sendOverlayMessage(
                Component.translatable("message.chronorift.freeze_active", count).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
        );
    }

    private static void activateRewind(ServerLevel level, ServerPlayer player) {
        Deque<Snapshot> history = PLAYER_HISTORY.get(player.getUUID());
        if (history == null || history.isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.chronorift.rewind_empty").withStyle(ChatFormatting.GRAY));
            return;
        }

        Snapshot snap = history.peekFirst();
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 24, 0.5, 0.8, 0.5, 0.06);

        player.teleportTo(snap.x, snap.y, snap.z);
        player.resetFallDistance();
        if (snap.health > player.getHealth()) {
            player.setHealth(Math.min(player.getMaxHealth(), snap.health));
        }

        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, snap.x, snap.y + 1.0, snap.z, 32, 0.6, 0.9, 0.6, 0.08);
        level.playSound(null, snap.x, snap.y, snap.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.35F);
        player.sendOverlayMessage(Component.translatable("message.chronorift.rewind_active").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
    }

    private static void activateOverdrive(ServerLevel level, ServerPlayer player) {
        int duration = 200; // 10 seconds
        player.addEffect(new MobEffectInstance(MobEffects.SPEED, duration, 2));
        player.addEffect(new MobEffectInstance(MobEffects.HASTE, duration, 2));
        player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, duration, 1));
        player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, duration, 1));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, duration, 0));

        // Accelerate nearby crops inside a 6-block radius
        BlockPos origin = player.blockPosition();
        int boostedCrops = 0;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-6, -2, -6), origin.offset(6, 2, 6))) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CropBlock crop) {
                int age = crop.getAge(state);
                int maxAge = crop.getMaxAge();
                if (age < maxAge) {
                    int nextAge = Math.min(maxAge, age + 2);
                    level.setBlock(pos, crop.getStateForAge(nextAge), 3);
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.25, 0.25, 0.25, 0.02);
                    boostedCrops++;
                }
            }
        }

        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.8, 0.9, 0.8, 0.12);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.45F);
        player.sendOverlayMessage(
                Component.translatable("message.chronorift.overdrive_active", boostedCrops).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
        );
    }

    private static void addInstability(ServerLevel level, ServerPlayer player, int amount) {
        UUID id = player.getUUID();
        int updated = PLAYER_INSTABILITY.getOrDefault(id, 0) + amount;
        if (updated >= 100) {
            PLAYER_INSTABILITY.put(id, 0);
            triggerTemporalSurge(level, player);
        } else {
            PLAYER_INSTABILITY.put(id, updated);
        }
    }

    private static void triggerTemporalSurge(ServerLevel level, ServerPlayer player) {
        int roll = level.getRandom().nextInt(3);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.9F, 1.15F);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1.2, player.getZ(), 50, 0.9, 1.1, 0.9, 0.15);

        switch (roll) {
            case 0 -> {
                player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 300, 3));
                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 300, 2));
                player.sendOverlayMessage(Component.translatable("message.chronorift.surge_shield").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD));
            }
            case 1 -> {
                ItemStack reward = new ItemStack(ModItems.CHRONO_SHARD, 1 + level.getRandom().nextInt(2));
                ItemEntity drop = new ItemEntity(level, player.getX(), player.getY() + 2.0, player.getZ(), reward);
                level.addFreshEntity(drop);
                player.sendOverlayMessage(Component.translatable("message.chronorift.surge_rain").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
            }
            default -> {
                AABB area = player.getBoundingBox().inflate(18.0);
                for (Monster mob : level.getEntitiesOfClass(Monster.class, area)) {
                    mob.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 60, 2));
                    mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0));
                }
                player.sendOverlayMessage(Component.translatable("message.chronorift.surge_shockwave").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
            }
        }
    }

    public static void onServerTick(MinecraftServer server) {
        tickCounter++;

        // Record player history every 5 ticks & slowly decay instability every 20 ticks
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            if (tickCounter % 5 == 0) {
                Deque<Snapshot> deque = PLAYER_HISTORY.computeIfAbsent(id, k -> new ArrayDeque<>());
                deque.addLast(new Snapshot(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(), player.getHealth()));
                while (deque.size() > MAX_SNAPSHOTS) {
                    deque.removeFirst();
                }
            }
            if (tickCounter % 20 == 0) {
                int inst = PLAYER_INSTABILITY.getOrDefault(id, 0);
                if (inst > 0) {
                    PLAYER_INSTABILITY.put(id, Math.max(0, inst - 1));
                }
            }
        }

        // Maintain frozen entities & unfreeze when timer expires
        Iterator<Map.Entry<UUID, FrozenEntity>> it = FROZEN_ENTITIES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, FrozenEntity> entry = it.next();
            FrozenEntity frozen = entry.getValue();
            Entity entity = frozen.level.getEntity(entry.getKey());
            if (entity == null || !entity.isAlive()) {
                it.remove();
                continue;
            }

            if (frozen.ticksLeft <= 1) {
                entity.setNoGravity(false);
                if (entity instanceof LivingEntity) {
                    entity.setDeltaMovement(entity.getDeltaMovement().add(0.0, 0.45, 0.0));
                }
                frozen.level.sendParticles(ParticleTypes.ENCHANT, entity.getX(), entity.getY() + 0.8, entity.getZ(), 10, 0.4, 0.4, 0.4, 0.1);
                it.remove();
            } else {
                entity.setDeltaMovement(Vec3.ZERO);
                entry.setValue(new FrozenEntity(frozen.level, frozen.ticksLeft - 1));
            }
        }
    }
}
