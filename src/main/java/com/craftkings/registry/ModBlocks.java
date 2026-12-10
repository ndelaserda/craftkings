package com.craftkings.registry;

import com.craftkings.CraftKingsMod;
import com.craftkings.block.SportsbookTerminalBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class ModBlocks {
	public static final Block SPORTSBOOK_TERMINAL = registerBlockWithItem(
			"sportsbook_terminal",
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.EMERALD)
					.strength(3.5F, 6.0F)
					.requiresCorrectToolForDrops()
					.sound(SoundType.METAL)
					.lightLevel(state -> 7)
	);

	private ModBlocks() {
	}

	private static Block registerBlockWithItem(String name, BlockBehaviour.Properties properties) {
		Identifier id = CraftKingsMod.id(name);
		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
		Block block = Registry.register(
				BuiltInRegistries.BLOCK,
				blockKey,
				new SportsbookTerminalBlock(properties.setId(blockKey))
		);

		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
		Registry.register(
				BuiltInRegistries.ITEM,
				itemKey,
				new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix())
		);
		return block;
	}

	public static void initialize() {
		// Triggers static registration
	}
}
