package com.chronorift.item;

import com.chronorift.ChronoRift;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

public class ModItemIds {
    public static final ResourceKey<Item> RIFT_CLOCK = create("rift_clock");
    public static final ResourceKey<Item> CHRONO_SHARD = create("chrono_shard");

    public static ResourceKey<Item> create(String name) {
        return ResourceKey.create(Registries.ITEM, ChronoRift.id(name));
    }
}
