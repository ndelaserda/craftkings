package com.craftkings.sports;

public record SportsEvent(
		String id,
		League league,
		String shortName,
		String awayAbbr,
		String awayName,
		int awayScore,
		String homeAbbr,
		String homeName,
		int homeScore,
		String startTimeIso,
		String statusDetail,
		GameState state,
		GameOdds odds
) {
	public boolean isBettable() {
		return state == GameState.PRE && odds != null && odds.hasAnyOdds();
	}

	public String selectionLabel(MarketType market) {
		GameOdds o = odds != null ? odds : GameOdds.EMPTY;
		return switch (market) {
			case AWAY_ML -> awayAbbr + " ML";
			case HOME_ML -> homeAbbr + " ML";
			case AWAY_SPREAD -> awayAbbr + " " + formatSignedLine(o.awaySpread());
			case HOME_SPREAD -> homeAbbr + " " + formatSignedLine(o.homeSpread());
			case OVER -> "O " + formatUnsignedLine(o.overUnder());
			case UNDER -> "U " + formatUnsignedLine(o.overUnder());
		};
	}

	public static String formatSignedLine(Double line) {
		if (line == null) {
			return "--";
		}
		String formatted = formatNumber(Math.abs(line));
		if (line > 0) {
			return "+" + formatted;
		} else if (line < 0) {
			return "-" + formatted;
		}
		return "PK";
	}

	public static String formatUnsignedLine(Double line) {
		if (line == null) {
			return "--";
		}
		return formatNumber(line);
	}

	public static String formatNumber(double value) {
		if (Math.abs(value - Math.rint(value)) < 1e-6) {
			return Long.toString(Math.round(value));
		}
		return String.format(java.util.Locale.US, "%.1f", value);
	}
}
