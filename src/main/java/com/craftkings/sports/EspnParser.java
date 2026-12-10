package com.craftkings.sports;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class EspnParser {
	private EspnParser() {
	}

	public static List<SportsEvent> parseScoreboard(League league, String json) {
		List<SportsEvent> result = new ArrayList<>();
		if (json == null || json.isBlank()) {
			return result;
		}
		JsonElement rootEl = JsonParser.parseString(json);
		if (!rootEl.isJsonObject()) {
			return result;
		}
		JsonObject root = rootEl.getAsJsonObject();
		JsonArray events = getArray(root, "events");
		if (events == null) {
			return result;
		}
		for (JsonElement element : events) {
			if (!element.isJsonObject()) {
				continue;
			}
			parseEventObject(league, element.getAsJsonObject()).ifPresent(result::add);
		}
		result.sort(Comparator
				.comparingInt((SportsEvent e) -> stateSortOrder(e.state()))
				.thenComparing(SportsEvent::startTimeIso));
		return result;
	}

	public static Optional<SportsEvent> parseEventSummary(League league, String json) {
		if (json == null || json.isBlank()) {
			return Optional.empty();
		}
		JsonElement rootEl = JsonParser.parseString(json);
		if (!rootEl.isJsonObject()) {
			return Optional.empty();
		}
		JsonObject root = rootEl.getAsJsonObject();
		JsonObject header = getObject(root, "header");
		if (header == null) {
			return Optional.empty();
		}
		String id = getString(header, "id", "");
		JsonArray competitions = getArray(header, "competitions");
		if (id.isEmpty() || competitions == null || competitions.isEmpty()) {
			return Optional.empty();
		}
		JsonObject comp = competitions.get(0).getAsJsonObject();
		return parseCompetition(league, id, getString(comp, "date", ""), comp, getArray(root, "pickcenter"));
	}

	private static Optional<SportsEvent> parseEventObject(League league, JsonObject event) {
		String id = getString(event, "id", "");
		String date = getString(event, "date", "");
		JsonArray competitions = getArray(event, "competitions");
		if (id.isEmpty() || competitions == null || competitions.isEmpty()) {
			return Optional.empty();
		}
		JsonObject comp = competitions.get(0).getAsJsonObject();
		return parseCompetition(league, id, date, comp, getArray(comp, "odds"));
	}

	private static Optional<SportsEvent> parseCompetition(
			League league,
			String id,
			String date,
			JsonObject comp,
			JsonArray oddsArray
	) {
		JsonArray competitors = getArray(comp, "competitors");
		if (competitors == null || competitors.size() < 2) {
			return Optional.empty();
		}

		String awayAbbr = "AWY";
		String awayName = "Away";
		int awayScore = 0;
		String homeAbbr = "HME";
		String homeName = "Home";
		int homeScore = 0;

		for (JsonElement el : competitors) {
			if (!el.isJsonObject()) {
				continue;
			}
			JsonObject c = el.getAsJsonObject();
			String side = getString(c, "homeAway", "");
			JsonObject team = getObject(c, "team");
			String abbr = team != null ? getString(team, "abbreviation", "TBD") : "TBD";
			String name = team != null ? getString(team, "displayName", abbr) : abbr;
			int score = parseIntSafe(getString(c, "score", "0"), 0);
			if ("away".equalsIgnoreCase(side)) {
				awayAbbr = abbr;
				awayName = name;
				awayScore = score;
			} else if ("home".equalsIgnoreCase(side)) {
				homeAbbr = abbr;
				homeName = name;
				homeScore = score;
			}
		}

		JsonObject status = getObject(comp, "status");
		JsonObject statusType = status != null ? getObject(status, "type") : null;
		String stateStr = statusType != null ? getString(statusType, "state", "pre") : "pre";
		String statusName = statusType != null ? getString(statusType, "name", "") : "";
		String detail = statusType != null
				? getString(statusType, "shortDetail", getString(statusType, "detail", ""))
				: "";
		GameState state = GameState.fromEspn(stateStr, statusName);

		GameOdds odds = parseOddsArray(oddsArray);
		String shortName = awayAbbr + " @ " + homeAbbr;

		return Optional.of(new SportsEvent(
				id,
				league,
				shortName,
				awayAbbr,
				awayName,
				awayScore,
				homeAbbr,
				homeName,
				homeScore,
				date,
				detail,
				state,
				odds
		));
	}

	public static GameOdds parseOddsArray(JsonArray oddsArray) {
		if (oddsArray == null || oddsArray.isEmpty()) {
			return GameOdds.EMPTY;
		}
		JsonObject chosen = null;
		for (JsonElement el : oddsArray) {
			if (!el.isJsonObject()) {
				continue;
			}
			JsonObject candidate = el.getAsJsonObject();
			if (chosen == null) {
				chosen = candidate;
			}
			JsonObject provider = getObject(candidate, "provider");
			String name = provider != null ? getString(provider, "name", "") : "";
			if (name.toLowerCase().contains("draftkings") || name.toLowerCase().contains("espn")) {
				chosen = candidate;
				break;
			}
		}
		if (chosen == null) {
			return GameOdds.EMPTY;
		}

		JsonObject providerObj = getObject(chosen, "provider");
		String provider = providerObj != null ? getString(providerObj, "name", "ESPN") : "ESPN";

		// 1. Moneyline (modern structured object + legacy fallback)
		Integer awayMl = null;
		Integer homeMl = null;
		JsonObject mlObj = getObject(chosen, "moneyline");
		if (mlObj != null) {
			awayMl = extractCloseOrOpenOdds(getObject(mlObj, "away"));
			homeMl = extractCloseOrOpenOdds(getObject(mlObj, "home"));
		}
		if (awayMl == null) {
			awayMl = getIntNullable(getObject(chosen, "awayTeamOdds"), "moneyLine");
		}
		if (homeMl == null) {
			homeMl = getIntNullable(getObject(chosen, "homeTeamOdds"), "moneyLine");
		}

		// 2. Point Spread (modern structured object + legacy fallback)
		Double awaySpread = null;
		Integer awaySpreadOdds = null;
		Double homeSpread = null;
		Integer homeSpreadOdds = null;

		JsonObject spreadObj = getObject(chosen, "pointSpread");
		if (spreadObj != null) {
			JsonObject awaySp = getObject(spreadObj, "away");
			JsonObject homeSp = getObject(spreadObj, "home");
			awaySpread = extractCloseOrOpenLine(awaySp);
			awaySpreadOdds = extractCloseOrOpenOdds(awaySp);
			homeSpread = extractCloseOrOpenLine(homeSp);
			homeSpreadOdds = extractCloseOrOpenOdds(homeSp);
		}
		if (homeSpread == null && chosen.has("spread") && !chosen.get("spread").isJsonNull()) {
			homeSpread = parseDoubleNullable(chosen.get("spread"));
		}
		if (homeSpread != null && awaySpread == null) {
			awaySpread = -homeSpread;
		} else if (awaySpread != null && homeSpread == null) {
			homeSpread = -awaySpread;
		}
		if (awaySpread != null && awaySpreadOdds == null) {
			Integer legacy = getIntNullable(getObject(chosen, "awayTeamOdds"), "spreadOdds");
			awaySpreadOdds = legacy != null ? legacy : -110;
		}
		if (homeSpread != null && homeSpreadOdds == null) {
			Integer legacy = getIntNullable(getObject(chosen, "homeTeamOdds"), "spreadOdds");
			homeSpreadOdds = legacy != null ? legacy : -110;
		}

		// 3. Over/Under Total (modern structured object + legacy fallback)
		Double overUnder = null;
		Integer overOdds = null;
		Integer underOdds = null;

		JsonObject totalObj = getObject(chosen, "total");
		if (totalObj != null) {
			JsonObject overObj = getObject(totalObj, "over");
			JsonObject underObj = getObject(totalObj, "under");
			overUnder = extractCloseOrOpenLine(overObj);
			if (overUnder == null) {
				overUnder = extractCloseOrOpenLine(underObj);
			}
			overOdds = extractCloseOrOpenOdds(overObj);
			underOdds = extractCloseOrOpenOdds(underObj);
		}
		if (overUnder == null && chosen.has("overUnder") && !chosen.get("overUnder").isJsonNull()) {
			overUnder = parseDoubleNullable(chosen.get("overUnder"));
		}
		if (overUnder != null) {
			if (overOdds == null) {
				Integer legacy = getIntNullable(chosen, "overOdds");
				overOdds = legacy != null ? legacy : -110;
			}
			if (underOdds == null) {
				Integer legacy = getIntNullable(chosen, "underOdds");
				underOdds = legacy != null ? legacy : -110;
			}
		}

		return new GameOdds(
				provider,
				awayMl,
				homeMl,
				awaySpread,
				awaySpreadOdds,
				homeSpread,
				homeSpreadOdds,
				overUnder,
				overOdds,
				underOdds
		);
	}

	private static Integer extractCloseOrOpenOdds(JsonObject sideObj) {
		if (sideObj == null) {
			return null;
		}
		Integer close = parseAmericanOddsElement(getNestedElement(sideObj, "close", "odds"));
		if (close != null) {
			return close;
		}
		return parseAmericanOddsElement(getNestedElement(sideObj, "open", "odds"));
	}

	private static Double extractCloseOrOpenLine(JsonObject sideObj) {
		if (sideObj == null) {
			return null;
		}
		Double close = parseLineElement(getNestedElement(sideObj, "close", "line"));
		if (close != null) {
			return close;
		}
		return parseLineElement(getNestedElement(sideObj, "open", "line"));
	}

	private static JsonElement getNestedElement(JsonObject obj, String outer, String inner) {
		JsonObject sub = getObject(obj, outer);
		if (sub == null || !sub.has(inner) || sub.get(inner).isJsonNull()) {
			return null;
		}
		return sub.get(inner);
	}

	public static Integer parseAmericanOddsElement(JsonElement el) {
		if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
			return null;
		}
		String raw = el.getAsString().trim().toUpperCase();
		if (raw.isEmpty() || raw.equals("OFF") || raw.equals("N/A") || raw.equals("--")) {
			return null;
		}
		if (raw.equals("EVEN") || raw.equals("EV") || raw.equals("PK")) {
			return 100;
		}
		try {
			int val = Integer.parseInt(raw.replace("+", ""));
			return val == 0 ? null : val;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public static Double parseLineElement(JsonElement el) {
		if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
			return null;
		}
		String raw = el.getAsString().trim().toLowerCase();
		if (raw.isEmpty() || raw.equals("off") || raw.equals("n/a") || raw.equals("--")) {
			return null;
		}
		if (raw.equals("pk") || raw.equals("even")) {
			return 0.0;
		}
		if (raw.startsWith("o") || raw.startsWith("u")) {
			raw = raw.substring(1).trim();
		}
		try {
			return Double.parseDouble(raw);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static Double parseDoubleNullable(JsonElement el) {
		if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
			return null;
		}
		try {
			return el.getAsDouble();
		} catch (Exception e) {
			return parseLineElement(el);
		}
	}

	private static Integer getIntNullable(JsonObject obj, String key) {
		if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
			return null;
		}
		return parseAmericanOddsElement(obj.get(key));
	}

	private static int stateSortOrder(GameState state) {
		return switch (state) {
			case PRE -> 0;
			case IN -> 1;
			case POST -> 2;
			case CANCELED -> 3;
		};
	}

	private static JsonObject getObject(JsonObject obj, String key) {
		if (obj == null || !obj.has(key) || !obj.get(key).isJsonObject()) {
			return null;
		}
		return obj.getAsJsonObject(key);
	}

	private static JsonArray getArray(JsonObject obj, String key) {
		if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) {
			return null;
		}
		return obj.getAsJsonArray(key);
	}

	private static String getString(JsonObject obj, String key, String fallback) {
		if (obj == null || !obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
			return fallback;
		}
		return obj.get(key).getAsString();
	}

	private static int parseIntSafe(String raw, int fallback) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		try {
			return Integer.parseInt(raw.trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
