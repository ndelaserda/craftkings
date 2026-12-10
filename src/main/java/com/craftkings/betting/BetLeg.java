package com.craftkings.betting;

import com.craftkings.sports.League;
import com.craftkings.sports.MarketType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record BetLeg(
		String eventId,
		League league,
		String matchup,
		MarketType market,
		String selectionLabel,
		double line,
		int americanOdds,
		LegStatus status,
		String finalScoreText
) {
	public static final Codec<BetLeg> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("eventId").forGetter(BetLeg::eventId),
			Codec.STRING.xmap(League::fromId, League::id).fieldOf("league").forGetter(BetLeg::league),
			Codec.STRING.fieldOf("matchup").forGetter(BetLeg::matchup),
			Codec.STRING.xmap(MarketType::fromName, MarketType::name).fieldOf("market").forGetter(BetLeg::market),
			Codec.STRING.fieldOf("selectionLabel").forGetter(BetLeg::selectionLabel),
			Codec.DOUBLE.fieldOf("line").forGetter(BetLeg::line),
			Codec.INT.fieldOf("americanOdds").forGetter(BetLeg::americanOdds),
			Codec.STRING.xmap(LegStatus::fromName, LegStatus::name).optionalFieldOf("status", LegStatus.PENDING).forGetter(BetLeg::status),
			Codec.STRING.optionalFieldOf("finalScoreText", "").forGetter(BetLeg::finalScoreText)
	).apply(instance, BetLeg::new));

	public BetLeg withResult(LegStatus newStatus, String newFinalScoreText) {
		return new BetLeg(eventId, league, matchup, market, selectionLabel, line, americanOdds, newStatus, newFinalScoreText);
	}
}
