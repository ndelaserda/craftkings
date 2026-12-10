package com.craftkings.registry;

import com.craftkings.CraftKingsMod;
import com.craftkings.item.BetSlipItem;
import com.craftkings.item.CraftKingsPhoneItem;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

public final class ModItems {
	public static final Item BET_SLIP = register(
			"bet_slip",
			props -> new BetSlipItem(props.stacksTo(1))
	);

	public static final Item CRAFTKINGS_PHONE = register(
			"craftkings_phone",
			props -> new CraftKingsPhoneItem(props.stacksTo(1))
	);

	private ModItems() {
	}

	private static Item register(String name, java.util.function.Function<Item.Properties, Item> factory) {
		Identifier id = CraftKingsMod.id(name);
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
	}

	public static void initialize() {
		ResourceKey<CreativeModeTab> functionalBlocks = ResourceKey.create(
				Registries.CREATIVE_MODE_TAB,
				Identifier.withDefaultNamespace("functional_blocks")
		);
		CreativeModeTabEvents.modifyOutputEvent(functionalBlocks).register(output -> {
			output.accept(ModBlocks.SPORTSBOOK_TERMINAL.asItem());
			output.accept(CRAFTKINGS_PHONE);
			output.accept(BET_SLIP);
		});
	}
}
