package com.craftkings.betting;

import com.craftkings.config.CraftKingsConfig;
import com.craftkings.sports.GameState;
import com.craftkings.sports.SportsEvent;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record BetSlip(
		UUID slipId,
		UUID playerUuid,
		String playerName,
		long placedAtEpochSec,
		WagerCurrency currency,
		int wagerAmount,
		List<BetLeg> legs,
		SlipStatus status,
		int settledPayoutAmount
) {
	public static final Codec<UUID> UUID_STRING_CODEC = Codec.STRING.xmap(UUID::fromString, UUID::toString);

	public static final Codec<BetSlip> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUID_STRING_CODEC.fieldOf("slipId").forGetter(BetSlip::slipId),
			UUID_STRING_CODEC.fieldOf("playerUuid").forGetter(BetSlip::playerUuid),
			Codec.STRING.fieldOf("playerName").forGetter(BetSlip::playerName),
			Codec.LONG.fieldOf("placedAtEpochSec").forGetter(BetSlip::placedAtEpochSec),
			Codec.STRING.xmap(WagerCurrency::fromId, WagerCurrency::id).fieldOf("currency").forGetter(BetSlip::currency),
			Codec.INT.fieldOf("wagerAmount").forGetter(BetSlip::wagerAmount),
			BetLeg.CODEC.listOf().fieldOf("legs").forGetter(BetSlip::legs),
			Codec.STRING.xmap(SlipStatus::fromName, SlipStatus::name).optionalFieldOf("status", SlipStatus.PENDING).forGetter(BetSlip::status),
			Codec.INT.optionalFieldOf("settledPayoutAmount", 0).forGetter(BetSlip::settledPayoutAmount)
	).apply(instance, BetSlip::new));

	public String shortCode() {
		return slipId.toString().substring(0, 8).toUpperCase();
	}

	public String betTypeTitle() {
		return legs.size() <= 1 ? "Single Bet" : legs.size() + "-Leg Parlay";
	}

	public int projectedPayout() {
		if (status == SlipStatus.WON || status == SlipStatus.PUSH || status == SlipStatus.CLAIMED) {
			return settledPayoutAmount;
		}
		if (status == SlipStatus.LOST || status == SlipStatus.CANCELED) {
			return 0;
		}
		int cap = CraftKingsConfig.get().ruleFor(currency).effectiveMaxPayout();
		return OddsCalculator.calculateProjectedPayout(wagerAmount, legs, cap);
	}

	public int combinedAmericanOdds() {
		return OddsCalculator.parlayAmericanOdds(legs);
	}

	public boolean canCancel(Map<String, SportsEvent> events) {
		if (status != SlipStatus.PENDING || legs.isEmpty()) {
			return false;
		}
		Instant now = Instant.now();
		for (BetLeg leg : legs) {
			if (leg.status() != LegStatus.PENDING) {
				return false;
			}
			SportsEvent event = events.get(leg.eventId());
			if (event == null || event.state() != GameState.PRE) {
				return false;
			}
			String startIso = event.startTimeIso();
			if (startIso != null && !startIso.isBlank()) {
				try {
					Instant kickoff = OffsetDateTime.parse(startIso).toInstant();
					if (!now.isBefore(kickoff)) {
						return false;
					}
				} catch (Exception ignored) {
				}
			}
		}
		return true;
	}

	public BetSlip evaluate(Map<String, SportsEvent> events) {
		if (status == SlipStatus.CLAIMED || status == SlipStatus.LOST || status == SlipStatus.CANCELED) {
			return this;
		}

		List<BetLeg> updatedLegs = new ArrayList<>(legs.size());
		boolean changed = false;

		for (BetLeg leg : legs) {
			SportsEvent event = events.get(leg.eventId());
			if (event != null) {
				String scoreText = switch (event.state()) {
					case PRE -> event.statusDetail();
					case IN -> event.awayAbbr() + " " + event.awayScore() + " - " + event.homeAbbr() + " " + event.homeScore() + " (" + event.statusDetail() + ")";
					case POST -> "Final: " + event.awayAbbr() + " " + event.awayScore() + " - " + event.homeAbbr() + " " + event.homeScore();
					case CANCELED -> "Canceled / Void";
				};
				LegStatus evaluated = leg.status() == LegStatus.PENDING
						? OddsCalculator.evaluateLeg(leg, event)
						: leg.status();
				if (evaluated != leg.status() || !scoreText.equals(leg.finalScoreText())) {
					changed = true;
				}
				updatedLegs.add(leg.withResult(evaluated, scoreText));
			} else {
				updatedLegs.add(leg);
			}
		}

		boolean anyLost = updatedLegs.stream().anyMatch(l -> l.status() == LegStatus.LOST);
		boolean anyPending = updatedLegs.stream().anyMatch(l -> l.status() == LegStatus.PENDING);
		boolean allPush = !updatedLegs.isEmpty() && updatedLegs.stream().allMatch(l -> l.status() == LegStatus.PUSH);

		SlipStatus newStatus;
		int newPayout;
		if (anyLost) {
			newStatus = SlipStatus.LOST;
			newPayout = 0;
		} else if (anyPending) {
			newStatus = SlipStatus.PENDING;
			newPayout = 0;
		} else if (allPush) {
			newStatus = SlipStatus.PUSH;
			newPayout = wagerAmount;
		} else {
			newStatus = SlipStatus.WON;
			int cap = CraftKingsConfig.get().ruleFor(currency).effectiveMaxPayout();
			newPayout = OddsCalculator.calculateProjectedPayout(wagerAmount, updatedLegs, cap);
		}

		if (!changed && newStatus == status && newPayout == settledPayoutAmount) {
			return this;
		}

		return new BetSlip(
				slipId,
				playerUuid,
				playerName,
				placedAtEpochSec,
				currency,
				wagerAmount,
				List.copyOf(updatedLegs),
				newStatus,
				newPayout
		);
	}

	public BetSlip markClaimed() {
		return new BetSlip(
				slipId,
				playerUuid,
				playerName,
				placedAtEpochSec,
				currency,
				wagerAmount,
				legs,
				SlipStatus.CLAIMED,
				settledPayoutAmount
		);
	}

	public BetSlip markCanceled() {
		return new BetSlip(
				slipId,
				playerUuid,
				playerName,
				placedAtEpochSec,
				currency,
				wagerAmount,
				legs,
				SlipStatus.CANCELED,
				wagerAmount
		);
	}
}
