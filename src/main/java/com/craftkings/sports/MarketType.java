package com.craftkings.sports;

public enum MarketType {
	AWAY_ML(MarketGroup.MONEYLINE, "Away ML"),
	HOME_ML(MarketGroup.MONEYLINE, "Home ML"),
	AWAY_SPREAD(MarketGroup.SPREAD, "Away Spread"),
	HOME_SPREAD(MarketGroup.SPREAD, "Home Spread"),
	OVER(MarketGroup.TOTAL, "Over"),
	UNDER(MarketGroup.TOTAL, "Under");

	public enum MarketGroup {
		MONEYLINE,
		SPREAD,
		TOTAL
	}

	private final MarketGroup group;
	private final String displayName;

	MarketType(MarketGroup group, String displayName) {
		this.group = group;
		this.displayName = displayName;
	}

	public MarketGroup group() {
		return group;
	}

	public String displayName() {
		return displayName;
	}

	public static MarketType fromName(String name) {
		for (MarketType type : values()) {
			if (type.name().equalsIgnoreCase(name)) {
				return type;
			}
		}
		return HOME_ML;
	}
}
