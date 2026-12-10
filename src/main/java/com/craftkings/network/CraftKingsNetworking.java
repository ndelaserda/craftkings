package com.craftkings.network;

import com.craftkings.CraftKingsMod;
import com.craftkings.betting.BetLeg;
import com.craftkings.betting.BetSlip;
import com.craftkings.betting.BetSlipStorage;
import com.craftkings.betting.BettingService;
import com.craftkings.betting.LegStatus;
import com.craftkings.betting.SlipStatus;
import com.craftkings.betting.WagerCurrency;
import com.craftkings.config.CraftKingsConfig;
import com.craftkings.sports.GameOdds;
import com.craftkings.sports.GameState;
import com.craftkings.sports.League;
import com.craftkings.sports.MarketType;
import com.craftkings.sports.SportsDataService;
import com.craftkings.sports.SportsEvent;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CraftKingsNetworking {
	private CraftKingsNetworking() {
	}

	public record SportsbookSyncPayload(
			boolean openScreen,
			String statusBanner,
			String toastMessage,
			boolean toastIsError,
			List<SportsEvent> events,
			Map<WagerCurrency, Integer> balances,
			List<BetSlip> playerSlips,
			int maxParlayLegs,
			Map<WagerCurrency, CraftKingsConfig.CurrencyRule> currencyRules
	) implements CustomPacketPayload {
		public static final Type<SportsbookSyncPayload> TYPE = new Type<>(CraftKingsMod.id("sportsbook_sync"));

		public static final StreamCodec<RegistryFriendlyByteBuf, SportsbookSyncPayload> STREAM_CODEC = new StreamCodec<>() {
			@Override
			public SportsbookSyncPayload decode(RegistryFriendlyByteBuf buf) {
				boolean openScreen = buf.readBoolean();
				String statusBanner = buf.readUtf();
				String toastMessage = buf.readUtf();
				boolean toastIsError = buf.readBoolean();

				int eventCount = buf.readVarInt();
				List<SportsEvent> events = new ArrayList<>(eventCount);
				for (int i = 0; i < eventCount; i++) {
					events.add(readEvent(buf));
				}

				Map<WagerCurrency, Integer> balances = new EnumMap<>(WagerCurrency.class);
				int balCount = buf.readVarInt();
				for (int i = 0; i < balCount; i++) {
					WagerCurrency currency = WagerCurrency.fromId(buf.readUtf());
					int amount = buf.readVarInt();
					balances.put(currency, amount);
				}

				int slipCount = buf.readVarInt();
				List<BetSlip> slips = new ArrayList<>(slipCount);
				for (int i = 0; i < slipCount; i++) {
					slips.add(readSlip(buf));
				}

				int maxParlayLegs = buf.readVarInt();
				int ruleCount = buf.readVarInt();
				Map<WagerCurrency, CraftKingsConfig.CurrencyRule> rules = new EnumMap<>(WagerCurrency.class);
				for (int i = 0; i < ruleCount; i++) {
					WagerCurrency currency = WagerCurrency.fromId(buf.readUtf());
					boolean enabled = buf.readBoolean();
					Integer minOdds = readNullableInt(buf);
					int minLegs = buf.readVarInt();
					int maxWager = buf.readVarInt();
					int maxPayout = buf.readVarInt();
					rules.put(currency, new CraftKingsConfig.CurrencyRule(enabled, minOdds, minLegs, maxWager, maxPayout));
				}

				return new SportsbookSyncPayload(openScreen, statusBanner, toastMessage, toastIsError, List.copyOf(events), balances, List.copyOf(slips), maxParlayLegs, rules);
			}

			@Override
			public void encode(RegistryFriendlyByteBuf buf, SportsbookSyncPayload payload) {
				buf.writeBoolean(payload.openScreen());
				buf.writeUtf(payload.statusBanner());
				buf.writeUtf(payload.toastMessage());
				buf.writeBoolean(payload.toastIsError());

				buf.writeVarInt(payload.events().size());
				for (SportsEvent event : payload.events()) {
					writeEvent(buf, event);
				}

				buf.writeVarInt(payload.balances().size());
				for (Map.Entry<WagerCurrency, Integer> entry : payload.balances().entrySet()) {
					buf.writeUtf(entry.getKey().id());
					buf.writeVarInt(entry.getValue());
				}

				buf.writeVarInt(payload.playerSlips().size());
				for (BetSlip slip : payload.playerSlips()) {
					writeSlip(buf, slip);
				}

				buf.writeVarInt(payload.maxParlayLegs());
				buf.writeVarInt(payload.currencyRules().size());
				for (Map.Entry<WagerCurrency, CraftKingsConfig.CurrencyRule> entry : payload.currencyRules().entrySet()) {
					buf.writeUtf(entry.getKey().id());
					CraftKingsConfig.CurrencyRule r = entry.getValue();
					buf.writeBoolean(r.enabled());
					writeNullableInt(buf, r.minAmericanOdds());
					buf.writeVarInt(r.minLegs());
					buf.writeVarInt(r.maxWager());
					buf.writeVarInt(r.maxPayout());
				}
			}
		};

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record PlaceBetPayload(
			WagerCurrency currency,
			int wagerAmount,
			List<BettingService.LegSelectionRequest> legs
	) implements CustomPacketPayload {
		public static final Type<PlaceBetPayload> TYPE = new Type<>(CraftKingsMod.id("place_bet"));

		public static final StreamCodec<RegistryFriendlyByteBuf, PlaceBetPayload> STREAM_CODEC = new StreamCodec<>() {
			@Override
			public PlaceBetPayload decode(RegistryFriendlyByteBuf buf) {
				WagerCurrency currency = WagerCurrency.fromId(buf.readUtf());
				int wagerAmount = buf.readVarInt();
				int count = buf.readVarInt();
				List<BettingService.LegSelectionRequest> legs = new ArrayList<>(count);
				for (int i = 0; i < count; i++) {
					String eventId = buf.readUtf();
					League league = League.fromId(buf.readUtf());
					MarketType market = MarketType.fromName(buf.readUtf());
					legs.add(new BettingService.LegSelectionRequest(eventId, league, market));
				}
				return new PlaceBetPayload(currency, wagerAmount, List.copyOf(legs));
			}

			@Override
			public void encode(RegistryFriendlyByteBuf buf, PlaceBetPayload payload) {
				buf.writeUtf(payload.currency().id());
				buf.writeVarInt(payload.wagerAmount());
				buf.writeVarInt(payload.legs().size());
				for (BettingService.LegSelectionRequest req : payload.legs()) {
					buf.writeUtf(req.eventId());
					buf.writeUtf(req.league().id());
					buf.writeUtf(req.market().name());
				}
			}
		};

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record ClaimSlipPayload(UUID slipId) implements CustomPacketPayload {
		public static final Type<ClaimSlipPayload> TYPE = new Type<>(CraftKingsMod.id("claim_slip"));

		public static final StreamCodec<RegistryFriendlyByteBuf, ClaimSlipPayload> STREAM_CODEC = new StreamCodec<>() {
			@Override
			public ClaimSlipPayload decode(RegistryFriendlyByteBuf buf) {
				return new ClaimSlipPayload(UUID.fromString(buf.readUtf()));
			}

			@Override
			public void encode(RegistryFriendlyByteBuf buf, ClaimSlipPayload payload) {
				buf.writeUtf(payload.slipId().toString());
			}
		};

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record CancelSlipPayload(UUID slipId) implements CustomPacketPayload {
		public static final Type<CancelSlipPayload> TYPE = new Type<>(CraftKingsMod.id("cancel_slip"));

		public static final StreamCodec<RegistryFriendlyByteBuf, CancelSlipPayload> STREAM_CODEC = new StreamCodec<>() {
			@Override
			public CancelSlipPayload decode(RegistryFriendlyByteBuf buf) {
				return new CancelSlipPayload(UUID.fromString(buf.readUtf()));
			}

			@Override
			public void encode(RegistryFriendlyByteBuf buf, CancelSlipPayload payload) {
				buf.writeUtf(payload.slipId().toString());
			}
		};

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record RefreshOddsPayload() implements CustomPacketPayload {
		public static final Type<RefreshOddsPayload> TYPE = new Type<>(CraftKingsMod.id("refresh_odds"));

		public static final StreamCodec<RegistryFriendlyByteBuf, RefreshOddsPayload> STREAM_CODEC = new StreamCodec<>() {
			@Override
			public RefreshOddsPayload decode(RegistryFriendlyByteBuf buf) {
				return new RefreshOddsPayload();
			}

			@Override
			public void encode(RegistryFriendlyByteBuf buf, RefreshOddsPayload payload) {
			}
		};

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static void registerPayloads() {
		PayloadTypeRegistry.clientboundPlay().register(SportsbookSyncPayload.TYPE, SportsbookSyncPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PlaceBetPayload.TYPE, PlaceBetPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ClaimSlipPayload.TYPE, ClaimSlipPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CancelSlipPayload.TYPE, CancelSlipPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(RefreshOddsPayload.TYPE, RefreshOddsPayload.STREAM_CODEC);
	}

	public static void registerServerReceivers() {
		ServerPlayNetworking.registerGlobalReceiver(PlaceBetPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				BettingService.ActionResult result = BettingService.placeBet(
						player,
						payload.currency(),
						payload.wagerAmount(),
						payload.legs()
				);
				sendSync(player, false, result.message(), !result.success());
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(ClaimSlipPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				BettingService.ActionResult result = BettingService.claimSlip(player, payload.slipId(), null);
				sendSync(player, false, result.message(), !result.success());
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(CancelSlipPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				BettingService.ActionResult result = BettingService.cancelSlip(player, payload.slipId(), null);
				sendSync(player, false, result.message(), !result.success());
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(RefreshOddsPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			MinecraftServer server = context.server();
			server.execute(() -> {
				SportsDataService sports = CraftKingsMod.getSportsService();
				if (sports.isRefreshing()) {
					sendSync(player, false, "Refresh already in progress...", false);
					return;
				}
				sendSync(player, false, "Fetching live ESPN odds...", false);
				sports.refreshAllAsync(true).thenRun(() -> server.execute(() -> {
					BettingService.evaluatePendingAndNotify(server);
					if (!player.hasDisconnected()) {
						sendSync(player, false, "Updated: " + sports.getLastStatusMessage(), false);
					}
				}));
			});
		});
	}

	public static void openSportsbookFor(ServerPlayer player) {
		BettingService.evaluatePendingAndNotify(player.level().getServer());
		sendSync(player, true, "", false);
	}

	public static void sendSync(ServerPlayer player, boolean openScreen, String toastMessage, boolean toastIsError) {
		SportsDataService sports = CraftKingsMod.getSportsService();
		Map<WagerCurrency, Integer> balances = new EnumMap<>(WagerCurrency.class);
		for (WagerCurrency currency : WagerCurrency.values()) {
			balances.put(currency, currency.countInInventory(player.getInventory()));
		}

		List<BetSlip> slips = BetSlipStorage.get(player.level().getServer()).getSlipsForPlayer(player.getUUID());
		for (BetSlip slip : slips) {
			BettingService.syncPlayerSlipItems(player, slip);
		}

		CraftKingsConfig config = CraftKingsConfig.get();
		SportsbookSyncPayload payload = new SportsbookSyncPayload(
				openScreen,
				sports.getLastStatusMessage(),
				toastMessage != null ? toastMessage : "",
				toastIsError,
				sports.getAllEvents(),
				balances,
				slips,
				config.maxParlayLegs(),
				config.allRules()
		);
		ServerPlayNetworking.send(player, payload);
	}

	private static void writeEvent(RegistryFriendlyByteBuf buf, SportsEvent event) {
		buf.writeUtf(event.id());
		buf.writeUtf(event.league().id());
		buf.writeUtf(event.shortName());
		buf.writeUtf(event.awayAbbr());
		buf.writeUtf(event.awayName());
		buf.writeVarInt(event.awayScore());
		buf.writeUtf(event.homeAbbr());
		buf.writeUtf(event.homeName());
		buf.writeVarInt(event.homeScore());
		buf.writeUtf(event.startTimeIso());
		buf.writeUtf(event.statusDetail());
		buf.writeUtf(event.state().name());

		GameOdds o = event.odds() != null ? event.odds() : GameOdds.EMPTY;
		buf.writeUtf(o.provider() != null ? o.provider() : "");
		writeNullableInt(buf, o.awayMoneyline());
		writeNullableInt(buf, o.homeMoneyline());
		writeNullableDouble(buf, o.awaySpread());
		writeNullableInt(buf, o.awaySpreadOdds());
		writeNullableDouble(buf, o.homeSpread());
		writeNullableInt(buf, o.homeSpreadOdds());
		writeNullableDouble(buf, o.overUnder());
		writeNullableInt(buf, o.overOdds());
		writeNullableInt(buf, o.underOdds());
	}

	private static SportsEvent readEvent(RegistryFriendlyByteBuf buf) {
		String id = buf.readUtf();
		League league = League.fromId(buf.readUtf());
		String shortName = buf.readUtf();
		String awayAbbr = buf.readUtf();
		String awayName = buf.readUtf();
		int awayScore = buf.readVarInt();
		String homeAbbr = buf.readUtf();
		String homeName = buf.readUtf();
		int homeScore = buf.readVarInt();
		String startTimeIso = buf.readUtf();
		String statusDetail = buf.readUtf();
		GameState state = GameState.valueOf(buf.readUtf());

		String provider = buf.readUtf();
		Integer awayMl = readNullableInt(buf);
		Integer homeMl = readNullableInt(buf);
		Double awaySpread = readNullableDouble(buf);
		Integer awaySpreadOdds = readNullableInt(buf);
		Double homeSpread = readNullableDouble(buf);
		Integer homeSpreadOdds = readNullableInt(buf);
		Double overUnder = readNullableDouble(buf);
		Integer overOdds = readNullableInt(buf);
		Integer underOdds = readNullableInt(buf);

		return new SportsEvent(
				id, league, shortName, awayAbbr, awayName, awayScore,
				homeAbbr, homeName, homeScore, startTimeIso, statusDetail, state,
				new GameOdds(provider, awayMl, homeMl, awaySpread, awaySpreadOdds, homeSpread, homeSpreadOdds, overUnder, overOdds, underOdds)
		);
	}

	private static void writeSlip(RegistryFriendlyByteBuf buf, BetSlip slip) {
		buf.writeUtf(slip.slipId().toString());
		buf.writeUtf(slip.playerUuid().toString());
		buf.writeUtf(slip.playerName());
		buf.writeVarLong(slip.placedAtEpochSec());
		buf.writeUtf(slip.currency().id());
		buf.writeVarInt(slip.wagerAmount());
		buf.writeUtf(slip.status().name());
		buf.writeVarInt(slip.settledPayoutAmount());
		buf.writeVarInt(slip.legs().size());
		for (BetLeg leg : slip.legs()) {
			buf.writeUtf(leg.eventId());
			buf.writeUtf(leg.league().id());
			buf.writeUtf(leg.matchup());
			buf.writeUtf(leg.market().name());
			buf.writeUtf(leg.selectionLabel());
			buf.writeDouble(leg.line());
			buf.writeVarInt(leg.americanOdds());
			buf.writeUtf(leg.status().name());
			buf.writeUtf(leg.finalScoreText());
		}
	}

	private static BetSlip readSlip(RegistryFriendlyByteBuf buf) {
		UUID slipId = UUID.fromString(buf.readUtf());
		UUID playerUuid = UUID.fromString(buf.readUtf());
		String playerName = buf.readUtf();
		long placedAt = buf.readVarLong();
		WagerCurrency currency = WagerCurrency.fromId(buf.readUtf());
		int wagerAmount = buf.readVarInt();
		SlipStatus status = SlipStatus.fromName(buf.readUtf());
		int settledPayout = buf.readVarInt();
		int legCount = buf.readVarInt();
		List<BetLeg> legs = new ArrayList<>(legCount);
		for (int i = 0; i < legCount; i++) {
			String eventId = buf.readUtf();
			League league = League.fromId(buf.readUtf());
			String matchup = buf.readUtf();
			MarketType market = MarketType.fromName(buf.readUtf());
			String selectionLabel = buf.readUtf();
			double line = buf.readDouble();
			int americanOdds = buf.readVarInt();
			LegStatus legStatus = LegStatus.fromName(buf.readUtf());
			String finalScore = buf.readUtf();
			legs.add(new BetLeg(eventId, league, matchup, market, selectionLabel, line, americanOdds, legStatus, finalScore));
		}
		return new BetSlip(slipId, playerUuid, playerName, placedAt, currency, wagerAmount, List.copyOf(legs), status, settledPayout);
	}

	private static void writeNullableInt(RegistryFriendlyByteBuf buf, Integer val) {
		buf.writeBoolean(val != null);
		if (val != null) {
			buf.writeVarInt(val);
		}
	}

	private static Integer readNullableInt(RegistryFriendlyByteBuf buf) {
		return buf.readBoolean() ? buf.readVarInt() : null;
	}

	private static void writeNullableDouble(RegistryFriendlyByteBuf buf, Double val) {
		buf.writeBoolean(val != null);
		if (val != null) {
			buf.writeDouble(val);
		}
	}

	private static Double readNullableDouble(RegistryFriendlyByteBuf buf) {
		return buf.readBoolean() ? buf.readDouble() : null;
	}
}
