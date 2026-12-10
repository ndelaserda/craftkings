package com.craftkings.sports;

public record GameOdds(
		String provider,
		Integer awayMoneyline,
		Integer homeMoneyline,
		Double awaySpread,
		Integer awaySpreadOdds,
		Double homeSpread,
		Integer homeSpreadOdds,
		Double overUnder,
		Integer overOdds,
		Integer underOdds
) {
	public static final GameOdds EMPTY = new GameOdds("", null, null, null, null, null, null, null, null, null);

	public boolean hasAnyOdds() {
		return awayMoneyline != null || homeMoneyline != null
				|| (awaySpread != null && awaySpreadOdds != null)
				|| (homeSpread != null && homeSpreadOdds != null)
				|| (overUnder != null && (overOdds != null || underOdds != null));
	}

	public Integer oddsFor(MarketType market) {
		return switch (market) {
			case AWAY_ML -> awayMoneyline;
			case HOME_ML -> homeMoneyline;
			case AWAY_SPREAD -> awaySpreadOdds;
			case HOME_SPREAD -> homeSpreadOdds;
			case OVER -> overOdds;
			case UNDER -> underOdds;
		};
	}

	public Double lineFor(MarketType market) {
		return switch (market) {
			case AWAY_ML, HOME_ML -> 0.0;
			case AWAY_SPREAD -> awaySpread;
			case HOME_SPREAD -> homeSpread;
			case OVER, UNDER -> overUnder;
		};
	}

	public boolean isAvailable(MarketType market) {
		Integer odds = oddsFor(market);
		if (odds == null || odds == 0) {
			return false;
		}
		return switch (market) {
			case AWAY_ML, HOME_ML -> true;
			case AWAY_SPREAD -> awaySpread != null;
			case HOME_SPREAD -> homeSpread != null;
			case OVER, UNDER -> overUnder != null;
		};
	}
}
