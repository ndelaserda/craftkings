package com.craftkings;

import com.craftkings.betting.BettingService;
import com.craftkings.command.CraftKingsCommands;
import com.craftkings.config.CraftKingsConfig;
import com.craftkings.network.CraftKingsNetworking;
import com.craftkings.registry.ModBlocks;
import com.craftkings.registry.ModComponents;
import com.craftkings.registry.ModItems;
import com.craftkings.sports.SportsDataService;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CraftKingsMod implements ModInitializer {
	public static final String MOD_ID = "craftkings";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static SportsDataService sportsService;
	private static int tickCounter = 0;

	@Override
	public void onInitialize() {
		CraftKingsConfig.loadOrCreate();
		sportsService = new SportsDataService();

		ModComponents.initialize();
		ModBlocks.initialize();
		ModItems.initialize();
		CraftKingsNetworking.registerPayloads();
		CraftKingsNetworking.registerServerReceivers();
		CraftKingsCommands.register();

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			LOGGER.info("CraftKings fetching initial live ESPN sportsbook odds...");
			sportsService.refreshAllAsync(true).thenRun(() ->
					server.execute(() -> BettingService.evaluatePendingAndNotify(server))
			);
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			tickCounter = 0;
		});

		// Periodically refresh ESPN odds & auto-settle bets every ~3 minutes (3600 ticks)
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			tickCounter++;
			if (tickCounter >= 3600) {
				tickCounter = 0;
				if (!server.getPlayerList().getPlayers().isEmpty() && sportsService.isStale()) {
					sportsService.refreshAllAsync(false).thenRun(() ->
							server.execute(() -> BettingService.evaluatePendingAndNotify(server))
					);
				}
			}
		});

		LOGGER.info("CraftKings Sportsbook initialized!");
	}

	public static SportsDataService getSportsService() {
		return sportsService;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
