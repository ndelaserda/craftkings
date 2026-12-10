package com.craftkings.command;

import com.craftkings.CraftKingsMod;
import com.craftkings.betting.BetSlip;
import com.craftkings.betting.BetSlipStorage;
import com.craftkings.betting.BettingService;
import com.craftkings.betting.OddsCalculator;
import com.craftkings.config.CraftKingsConfig;
import com.craftkings.network.CraftKingsNetworking;
import com.craftkings.sports.GameOdds;
import com.craftkings.sports.GameState;
import com.craftkings.sports.League;
import com.craftkings.sports.SportsEvent;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class CraftKingsCommands {
	private static final String DEMO_NBA_ID = "demo_nba_1";
	private static final String DEMO_NFL_ID = "demo_nfl_1";

	private CraftKingsCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			registerRoot(dispatcher, "craftkings");
			registerRoot(dispatcher, "ck");
		});
	}

	private static void registerRoot(CommandDispatcher<CommandSourceStack> dispatcher, String name) {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(name)
				.executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					CraftKingsNetworking.openSportsbookFor(player);
					return 1;
				})
				.then(Commands.literal("open")
						.executes(ctx -> {
							ServerPlayer player = ctx.getSource().getPlayerOrException();
							CraftKingsNetworking.openSportsbookFor(player);
							return 1;
						}))
				.then(Commands.literal("refresh")
						.executes(ctx -> {
							CommandSourceStack source = ctx.getSource();
							MinecraftServer server = source.getServer();
							source.sendSuccess(() -> Component.literal("[CraftKings] Refreshing live ESPN odds & scores...")
									.withStyle(ChatFormatting.YELLOW), false);
							CraftKingsMod.getSportsService().refreshAllAsync(true).thenRun(() -> server.execute(() -> {
								BettingService.evaluatePendingAndNotify(server);
								source.sendSuccess(() -> Component.literal("[CraftKings] " + CraftKingsMod.getSportsService().getLastStatusMessage())
										.withStyle(ChatFormatting.GREEN), false);
							}));
							return 1;
						}))
				.then(Commands.literal("slips")
						.executes(ctx -> {
							ServerPlayer player = ctx.getSource().getPlayerOrException();
							BettingService.evaluatePendingAndNotify(player.level().getServer());
							List<BetSlip> slips = BetSlipStorage.get(player.level().getServer()).getSlipsForPlayer(player.getUUID());
							if (slips.isEmpty()) {
								player.sendSystemMessage(Component.literal("[CraftKings] You haven't placed any bets yet. Visit a CraftKings Terminal or run /craftkings!")
										.withStyle(ChatFormatting.GRAY));
								return 1;
							}
							player.sendSystemMessage(Component.literal("═══ Your CraftKings Slips (" + slips.size() + ") ═══")
									.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
							for (BetSlip slip : slips.stream().limit(10).toList()) {
								player.sendSystemMessage(Component.literal(" #" + slip.shortCode() + " ")
										.withStyle(ChatFormatting.GOLD)
										.append(Component.literal("[" + slip.status().label() + "] ").withStyle(ChatFormatting.YELLOW))
										.append(Component.literal(slip.betTypeTitle() + " (" + OddsCalculator.formatAmerican(slip.combinedAmericanOdds()) + ") ")
												.withStyle(ChatFormatting.WHITE))
										.append(Component.literal(slip.currency().formatAmount(slip.wagerAmount()) + " -> " + slip.currency().formatAmount(slip.projectedPayout()))
												.withStyle(ChatFormatting.GREEN)));
							}
							return 1;
						}))
				.then(Commands.literal("reload")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(ctx -> {
							CraftKingsConfig.loadOrCreate();
							ctx.getSource().sendSuccess(() -> Component.literal("[CraftKings] Reloaded config/craftkings.json!")
									.withStyle(ChatFormatting.GREEN), false);
							return 1;
						}))
				.then(Commands.literal("demo")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.literal("spawn")
								.executes(ctx -> {
									spawnDemoGames();
									ctx.getSource().sendSuccess(() -> Component.literal("[CraftKings] Spawned 2 demo games (NBA: LAL @ BOS, NFL: KC @ BUF) for testing parlays!")
											.withStyle(ChatFormatting.GREEN), false);
									return 1;
								}))
						.then(Commands.literal("settle")
								.executes(ctx -> {
									settleDemoGames(ctx.getSource().getServer());
									ctx.getSource().sendSuccess(() -> Component.literal("[CraftKings] Settled demo games! LAL 118 - BOS 109 (Over), KC 31 - BUF 24 (Over). Right-click your Bet Slip to cash out!")
											.withStyle(ChatFormatting.GREEN), false);
									return 1;
								}))
						.then(Commands.literal("clear")
								.executes(ctx -> {
									CraftKingsMod.getSportsService().clearDemoEvents();
									ctx.getSource().sendSuccess(() -> Component.literal("[CraftKings] Cleared demo games.")
											.withStyle(ChatFormatting.GRAY), false);
									return 1;
								})));

		dispatcher.register(root);
	}

	private static void spawnDemoGames() {
		CraftKingsMod.getSportsService().putDemoEvent(new SportsEvent(
				DEMO_NBA_ID,
				League.NBA,
				"LAL @ BOS",
				"LAL",
				"Los Angeles Lakers",
				0,
				"BOS",
				"Boston Celtics",
				0,
				"2099-01-01T00:00Z",
				"DEMO UPCOMING",
				GameState.PRE,
				new GameOdds("CraftKings Demo", +145, -170, +3.5, -110, -3.5, -110, 220.5, -110, -110)
		));
		CraftKingsMod.getSportsService().putDemoEvent(new SportsEvent(
				DEMO_NFL_ID,
				League.NFL,
				"KC @ BUF",
				"KC",
				"Kansas City Chiefs",
				0,
				"BUF",
				"Buffalo Bills",
				0,
				"2099-01-01T01:00Z",
				"DEMO UPCOMING",
				GameState.PRE,
				new GameOdds("CraftKings Demo", +120, -140, +2.5, -110, -2.5, -110, 48.5, -110, -110)
		));
	}

	private static void settleDemoGames(MinecraftServer server) {
		CraftKingsMod.getSportsService().putDemoEvent(new SportsEvent(
				DEMO_NBA_ID,
				League.NBA,
				"LAL @ BOS",
				"LAL",
				"Los Angeles Lakers",
				118,
				"BOS",
				"Boston Celtics",
				109,
				"2099-01-01T00:00Z",
				"Final (Demo)",
				GameState.POST,
				new GameOdds("CraftKings Demo", +145, -170, +3.5, -110, -3.5, -110, 220.5, -110, -110)
		));
		CraftKingsMod.getSportsService().putDemoEvent(new SportsEvent(
				DEMO_NFL_ID,
				League.NFL,
				"KC @ BUF",
				"KC",
				"Kansas City Chiefs",
				31,
				"BUF",
				"Buffalo Bills",
				24,
				"2099-01-01T01:00Z",
				"Final (Demo)",
				GameState.POST,
				new GameOdds("CraftKings Demo", +120, -140, +2.5, -110, -2.5, -110, 48.5, -110, -110)
		));
		BettingService.evaluatePendingAndNotify(server);
	}
}
