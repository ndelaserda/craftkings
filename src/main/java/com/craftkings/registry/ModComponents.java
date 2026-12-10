package com.craftkings.registry;

import com.craftkings.CraftKingsMod;
import com.craftkings.betting.BetSlipData;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;

public final class ModComponents {
	public static final DataComponentType<BetSlipData> BET_SLIP_DATA = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			CraftKingsMod.id("bet_slip_data"),
			DataComponentType.<BetSlipData>builder()
					.persistent(BetSlipData.CODEC)
					.networkSynchronized(BetSlipData.STREAM_CODEC)
					.build()
	);

	private ModComponents() {
	}

	public static void initialize() {
		// Triggers static registration
	}
}
