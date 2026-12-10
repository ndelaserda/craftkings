package com.craftkings.sports;

public enum League {
	NFL("nfl", "NFL", "football", "nfl", 0xFF1D4ED8),
	NBA("nba", "NBA", "basketball", "nba", 0xFFDC2626),
	MLB("mlb", "MLB", "baseball", "mlb", 0xFF0F766E),
	NHL("nhl", "NHL", "hockey", "nhl", 0xFF475569);

	private final String id;
	private final String displayName;
	private final String espnSport;
	private final String espnLeague;
	private final int accentColor;

	League(String id, String displayName, String espnSport, String espnLeague, int accentColor) {
		this.id = id;
		this.displayName = displayName;
		this.espnSport = espnSport;
		this.espnLeague = espnLeague;
		this.accentColor = accentColor;
	}

	public String id() {
		return id;
	}

	public String displayName() {
		return displayName;
	}

	public String espnSport() {
		return espnSport;
	}

	public String espnLeague() {
		return espnLeague;
	}

	public int accentColor() {
		return accentColor;
	}

	public String scoreboardUrl(String datesParam) {
		String base = "https://site.api.espn.com/apis/site/v2/sports/" + espnSport + "/" + espnLeague + "/scoreboard";
		if (datesParam != null && !datesParam.isBlank()) {
			return base + "?dates=" + datesParam;
		}
		return base;
	}

	public String summaryUrl(String eventId) {
		return "https://site.api.espn.com/apis/site/v2/sports/" + espnSport + "/" + espnLeague + "/summary?event=" + eventId;
	}

	public static League fromId(String id) {
		if (id == null) {
			return NBA;
		}
		for (League league : values()) {
			if (league.id.equalsIgnoreCase(id) || league.name().equalsIgnoreCase(id)) {
				return league;
			}
		}
		return NBA;
	}
}
