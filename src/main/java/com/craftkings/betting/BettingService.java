package com.craftkings.betting;

import com.craftkings.CraftKingsMod;
import com.craftkings.config.CraftKingsConfig;
import com.craftkings.registry.ModComponents;
import com.craftkings.registry.ModItems;
import com.craftkings.sports.GameOdds;
import com.craftkings.sports.GameState;
import com.craftkings.sports.League;
import com.craftkings.sports.MarketType;
import com.craftkings.sports.SportsDataService;
import com.craftkings.sports.SportsEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class BettingService {
	private BettingService() {
	}

	public record LegSelectionRequest(String eventId, League league, MarketType market) {
	}

	public record ActionResult(boolean success, String message, BetSlip slip) {
	}

	public static ActionResult placeBet(
			ServerPlayer player,
			WagerCurrency currency,
			int wagerAmount,
			List<LegSelectionRequest> requests
	) {
		CraftKingsConfig config = CraftKingsConfig.get();
		CraftKingsConfig.CurrencyRule rule = config.ruleFor(currency);

		if (!rule.enabled()) {
			return new ActionResult(false, "Betting with " + currency.pluralName() + " is disabled on this server.", null);
		}
		if (wagerAmount <= 0) {
			return new ActionResult(false, "Wager amount must be at least 1.", null);
		}
		if (rule.maxWager() > 0 && wagerAmount > rule.maxWager()) {
			return new ActionResult(false, "Max wager for " + currency.pluralName() + " is " + rule.maxWager() + ".", null);
		}
		if (requests == null || requests.isEmpty()) {
			return new ActionResult(false, "Add at least one game leg to your slip.", null);
		}
		if (requests.size() < rule.minLegs()) {
			return new ActionResult(false, currency.pluralName() + " requires at least " + rule.minLegs() + " parlay legs.", null);
		}
		if (requests.size() > config.maxParlayLegs()) {
			return new ActionResult(false, "Parlays are limited to " + config.maxParlayLegs() + " legs.", null);
		}

		SportsDataService sports = CraftKingsMod.getSportsService();
		List<BetLeg> validatedLegs = new ArrayList<>();
		Set<String> seenGameMarkets = new HashSet<>();

		for (LegSelectionRequest req : requests) {
			Optional<SportsEvent> optEvent = sports.getEventById(req.eventId());
			if (optEvent.isEmpty()) {
				return new ActionResult(false, "One of your selected games is no longer available. Try refreshing.", null);
			}
			SportsEvent event = optEvent.get();
			if (event.state() != GameState.PRE) {
				return new ActionResult(false, event.shortName() + " has already started or finished!", null);
			}
			GameOdds odds = event.odds();
			if (odds == null || !odds.isAvailable(req.market())) {
				return new ActionResult(false, "Selected odds are not available for " + event.shortName() + ".", null);
			}

			String conflictKey = event.id() + ":" + req.market().group().name();
			if (!seenGameMarkets.add(conflictKey)) {
				return new ActionResult(false, "Conflicting legs on " + event.shortName() + " (" + req.market().group().name() + ").", null);
			}

			int americanOdds = odds.oddsFor(req.market());
			Double line = odds.lineFor(req.market());
			validatedLegs.add(new BetLeg(
					event.id(),
					event.league(),
					event.shortName(),
					req.market(),
					event.selectionLabel(req.market()),
					line != null ? line : 0.0,
					americanOdds,
					LegStatus.PENDING,
					event.statusDetail()
			));
		}

		int combinedOdds = OddsCalculator.parlayAmericanOdds(validatedLegs);
		if (!rule.meetsOdds(combinedOdds)) {
			return new ActionResult(false, currency.pluralName() + " requires at least "
					+ OddsCalculator.formatAmerican(rule.minAmericanOdds()) + " odds (yours: "
					+ OddsCalculator.formatAmerican(combinedOdds) + ").", null);
		}
		if (!OddsCalculator.hasRealProfit(wagerAmount, validatedLegs)) {
			return new ActionResult(false, "Wager is too small for these odds (0 profit). Increase wager or add legs!", null);
		}

		if (currency.countInInventory(player.getInventory()) < wagerAmount) {
			return new ActionResult(false, "Not enough " + currency.pluralName() + " in your inventory!", null);
		}

		if (!currency.consumeFromInventory(player, wagerAmount)) {
			return new ActionResult(false, "Could not deduct " + currency.formatAmount(wagerAmount) + ".", null);
		}

		BetSlip slip = new BetSlip(
				UUID.randomUUID(),
				player.getUUID(),
				player.getName().getString(),
				Instant.now().getEpochSecond(),
				currency,
				wagerAmount,
				List.copyOf(validatedLegs),
				SlipStatus.PENDING,
				0
		);

		BetSlipStorage.get(player.level().getServer()).addSlip(slip);

		ItemStack ticket = createPhysicalSlip(slip);
		if (!player.getInventory().add(ticket)) {
			player.spawnAtLocation(player.level(), ticket);
		}

		ServerLevel level = player.level();
		level.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.9f, 1.15f);

		String oddsStr = OddsCalculator.formatAmerican(slip.combinedAmericanOdds());
		String msg = "Placed " + slip.betTypeTitle() + " #" + slip.shortCode()
				+ " (" + oddsStr + ") for " + currency.formatAmount(wagerAmount)
				+ " -> Est. Payout: " + currency.formatAmount(slip.projectedPayout());
		player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
				.append(Component.literal(msg).withStyle(ChatFormatting.GREEN)));

		return new ActionResult(true, msg, slip);
	}

	public static ItemStack createPhysicalSlip(BetSlip slip) {
		ItemStack stack = new ItemStack(ModItems.BET_SLIP, 1);
		stack.set(ModComponents.BET_SLIP_DATA, BetSlipData.fromSlip(slip));
		return stack;
	}

	public static ActionResult claimSlip(ServerPlayer player, UUID slipId, ItemStack preferredStack) {
		MinecraftServer server = player.level().getServer();
		BetSlipStorage storage = BetSlipStorage.get(server);
		Optional<BetSlip> opt = storage.getSlip(slipId);
		if (opt.isEmpty()) {
			return new ActionResult(false, "Slip not found in this world's CraftKings ledger.", null);
		}

		BetSlip slip = opt.get().evaluate(CraftKingsMod.getSportsService().getEventMap());
		storage.updateSlip(slip);
		syncPlayerSlipItems(player, slip);

		if (slip.status() == SlipStatus.CLAIMED) {
			return new ActionResult(false, "Slip #" + slip.shortCode() + " has already been paid out!", slip);
		}
		if (slip.status() == SlipStatus.CANCELED) {
			removeAllMatchingPhysicalSlips(player, slipId, preferredStack);
			return new ActionResult(false, "Slip #" + slip.shortCode() + " was already canceled & refunded.", slip);
		}
		if (slip.status() == SlipStatus.PENDING) {
			long wonCount = slip.legs().stream().filter(l -> l.status() == LegStatus.WON).count();
			String msg = "Slip #" + slip.shortCode() + " is still LIVE (" + wonCount + "/" + slip.legs().size() + " legs hit). Check back once games finish!";
			player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
					.append(Component.literal(msg).withStyle(ChatFormatting.YELLOW)));
			return new ActionResult(false, msg, slip);
		}
		if (slip.status() == SlipStatus.LOST) {
			fizzleLostSlip(player, slip, preferredStack);
			String msg = "Slip #" + slip.shortCode() + " busted and fizzled into smoke!";
			player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
					.append(Component.literal(msg).withStyle(ChatFormatting.RED)));
			return new ActionResult(true, msg, slip);
		}

		// Must hold a matching physical Bet Slip item to cash in (anti-dupe + physical ticket mechanic)
		if (!consumeMatchingPhysicalSlip(player, slipId, preferredStack)) {
			return new ActionResult(false, "You must have physical Bet Slip #" + slip.shortCode() + " in your inventory to cash it in!", slip);
		}

		int payout = slip.settledPayoutAmount();
		BetSlip claimed = slip.markClaimed();
		storage.updateSlip(claimed);

		slip.currency().givePayout(player, payout);

		ServerLevel level = player.level();
		level.playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.85f, 1.1f);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.2, player.getZ(), 24, 0.6, 0.5, 0.6, 0.1);
		level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1.2, player.getZ(), 18, 0.5, 0.5, 0.5, 0.15);

		String verb = slip.status() == SlipStatus.PUSH ? "Refunded" : "CASHED OUT";
		String msg = verb + " Slip #" + slip.shortCode() + "! Paid " + slip.currency().formatPayoutBreakdown(payout) + "!";
		player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
				.append(Component.literal(msg).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)));

		return new ActionResult(true, msg, claimed);
	}

	public static ActionResult cancelSlip(ServerPlayer player, UUID slipId, ItemStack preferredStack) {
		MinecraftServer server = player.level().getServer();
		BetSlipStorage storage = BetSlipStorage.get(server);
		Optional<BetSlip> opt = storage.getSlip(slipId);
		if (opt.isEmpty()) {
			return new ActionResult(false, "Slip not found in this world's CraftKings ledger.", null);
		}

		var eventMap = CraftKingsMod.getSportsService().getEventMap();
		BetSlip slip = opt.get().evaluate(eventMap);
		storage.updateSlip(slip);

		if (slip.status() == SlipStatus.CANCELED) {
			removeAllMatchingPhysicalSlips(player, slipId, preferredStack);
			return new ActionResult(false, "Slip #" + slip.shortCode() + " was already canceled.", slip);
		}
		if (slip.status() == SlipStatus.LOST) {
			fizzleLostSlip(player, slip, preferredStack);
			String msg = "Too late — Slip #" + slip.shortCode() + " already busted and fizzled away!";
			player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
					.append(Component.literal(msg).withStyle(ChatFormatting.RED)));
			return new ActionResult(false, msg, slip);
		}
		if (!slip.canCancel(eventMap)) {
			String msg = "Cannot cancel Slip #" + slip.shortCode() + " — a game on this slip has already started!";
			player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 0.95f);
			player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
					.append(Component.literal(msg).withStyle(ChatFormatting.RED)));
			return new ActionResult(false, msg, slip);
		}

		if (!consumeMatchingPhysicalSlip(player, slipId, preferredStack)) {
			return new ActionResult(false, "You must have physical Bet Slip #" + slip.shortCode() + " in your inventory to cancel it!", slip);
		}

		BetSlip canceled = slip.markCanceled();
		storage.updateSlip(canceled);
		slip.currency().givePayout(player, slip.wagerAmount());

		ServerLevel level = player.level();
		level.playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.9f, 1.0f);
		level.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.6f, 0.85f);

		String msg = "Canceled Slip #" + slip.shortCode() + " and refunded " + slip.currency().formatPayoutBreakdown(slip.wagerAmount()) + " (1:1).";
		player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
				.append(Component.literal(msg).withStyle(ChatFormatting.AQUA)));
		return new ActionResult(true, msg, canceled);
	}

	public static boolean fizzleLostSlip(ServerPlayer player, BetSlip slip, ItemStack preferredStack) {
		boolean removed = removeAllMatchingPhysicalSlips(player, slip.slipId(), preferredStack);
		ServerLevel level = player.level();
		level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.85f, 0.85f);
		level.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.45f, 0.65f);
		double x = player.getX();
		double y = player.getY() + 1.1;
		double z = player.getZ();
		level.sendParticles(ParticleTypes.WITCH, x, y, z, 22, 0.45, 0.45, 0.45, 0.06);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y, z, 20, 0.45, 0.45, 0.45, 0.08);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 14, 0.35, 0.35, 0.35, 0.04);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 10, 0.35, 0.35, 0.35, 0.03);
		return removed;
	}

	private static boolean removeAllMatchingPhysicalSlips(ServerPlayer player, UUID slipId, ItemStack preferredStack) {
		boolean removed = false;
		if (preferredStack != null && !preferredStack.isEmpty() && matchesSlip(preferredStack, slipId)) {
			preferredStack.setCount(0);
			removed = true;
		}
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (matchesSlip(stack, slipId)) {
				stack.setCount(0);
				removed = true;
			}
		}
		if (removed) {
			inv.setChanged();
			player.inventoryMenu.broadcastChanges();
			player.containerMenu.broadcastChanges();
		}
		return removed;
	}

	private static boolean consumeMatchingPhysicalSlip(ServerPlayer player, UUID slipId, ItemStack preferredStack) {
		if (preferredStack != null && !preferredStack.isEmpty() && matchesSlip(preferredStack, slipId)) {
			preferredStack.shrink(1);
			player.getInventory().setChanged();
			return true;
		}
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (matchesSlip(stack, slipId)) {
				stack.shrink(1);
				inv.setChanged();
				return true;
			}
		}
		return false;
	}

	private static boolean matchesSlip(ItemStack stack, UUID slipId) {
		if (!stack.is(ModItems.BET_SLIP)) {
			return false;
		}
		BetSlipData data = stack.get(ModComponents.BET_SLIP_DATA);
		return data != null && slipId.equals(data.slipId());
	}

	public static void syncPlayerSlipItems(ServerPlayer player, BetSlip slip) {
		BetSlipData updatedData = BetSlipData.fromSlip(slip);
		Inventory inv = player.getInventory();
		boolean changed = false;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (matchesSlip(stack, slip.slipId())) {
				stack.set(ModComponents.BET_SLIP_DATA, updatedData);
				changed = true;
			}
		}
		if (changed) {
			inv.setChanged();
		}
	}

	public static void evaluatePendingAndNotify(MinecraftServer server) {
		if (server == null) {
			return;
		}
		BetSlipStorage storage = BetSlipStorage.get(server);
		SportsDataService sports = CraftKingsMod.getSportsService();

		// Trigger async summary lookups for older pending events no longer on the rolling scoreboard
		Set<String> missingEvents = new HashSet<>();
		for (BetSlip pending : storage.getPendingSlips()) {
			for (BetLeg leg : pending.legs()) {
				if (leg.status() == LegStatus.PENDING && sports.getEventById(leg.eventId()).isEmpty()) {
					if (missingEvents.add(leg.eventId())) {
						sports.fetchEventSummaryAsync(leg.league(), leg.eventId()).thenAccept(opt -> {
							if (opt.isPresent()) {
								server.execute(() -> applySettlementPass(server));
							}
						});
					}
				}
			}
		}

		applySettlementPass(server);
	}

	private static void applySettlementPass(MinecraftServer server) {
		BetSlipStorage storage = BetSlipStorage.get(server);
		List<BetSlip> newlySettled = storage.evaluateAllPending(CraftKingsMod.getSportsService().getEventMap());

		for (BetSlip settled : newlySettled) {
			ServerPlayer player = server.getPlayerList().getPlayer(settled.playerUuid());
			if (player == null) {
				continue;
			}
			syncPlayerSlipItems(player, settled);
			if (settled.status() == SlipStatus.WON) {
				player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
						.append(Component.literal("YOUR " + settled.betTypeTitle().toUpperCase() + " #" + settled.shortCode()
								+ " HIT! Right-click your Bet Slip or visit a CraftKings Terminal to claim "
								+ settled.currency().formatAmount(settled.settledPayoutAmount()) + "!")
								.withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)));
				player.level().playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.2f);
			} else if (settled.status() == SlipStatus.PUSH) {
				player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
						.append(Component.literal("Slip #" + settled.shortCode() + " pushed. Claim your refund of "
								+ settled.currency().formatAmount(settled.settledPayoutAmount()) + "!")
								.withStyle(ChatFormatting.AQUA)));
			} else if (settled.status() == SlipStatus.LOST) {
				fizzleLostSlip(player, settled, null);
				player.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
						.append(Component.literal("Slip #" + settled.shortCode() + " (" + settled.betTypeTitle() + ") busted and fizzled into smoke!")
								.withStyle(ChatFormatting.RED)));
			}
		}
	}
}
