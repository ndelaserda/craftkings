package com.craftkings.config;

import com.craftkings.CraftKingsMod;
import com.craftkings.betting.OddsCalculator;
import com.craftkings.betting.WagerCurrency;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

public final class CraftKingsConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();

	public record CurrencyRule(
			boolean enabled,
			Integer minAmericanOdds,
			int minLegs,
			int maxWager,
			int maxPayout
	) {
		public boolean hasMinOdds() {
			return minAmericanOdds != null && minAmericanOdds != 0;
		}

		public boolean meetsOdds(int slipAmericanOdds) {
			if (!hasMinOdds()) {
				return true;
			}
			return OddsCalculator.meetsMinAmericanOdds(slipAmericanOdds, minAmericanOdds);
		}

		public int effectiveMaxPayout() {
			return maxPayout > 0 ? Math.min(maxPayout, OddsCalculator.MAX_PAYOUT) : OddsCalculator.MAX_PAYOUT;
		}
	}

	private static volatile CraftKingsConfig instance = defaults();

	private final int maxParlayLegs;
	private final Map<WagerCurrency, CurrencyRule> currencyRules;

	public CraftKingsConfig(int maxParlayLegs, Map<WagerCurrency, CurrencyRule> currencyRules) {
		this.maxParlayLegs = Math.max(1, Math.min(20, maxParlayLegs));
		EnumMap<WagerCurrency, CurrencyRule> copy = new EnumMap<>(WagerCurrency.class);
		for (WagerCurrency currency : WagerCurrency.values()) {
			copy.put(currency, currencyRules.getOrDefault(currency, defaultRuleFor(currency)));
		}
		this.currencyRules = copy;
	}

	public static CraftKingsConfig get() {
		return instance;
	}

	public static CraftKingsConfig defaults() {
		EnumMap<WagerCurrency, CurrencyRule> rules = new EnumMap<>(WagerCurrency.class);
		for (WagerCurrency currency : WagerCurrency.values()) {
			rules.put(currency, defaultRuleFor(currency));
		}
		return new CraftKingsConfig(10, rules);
	}

	public static CurrencyRule defaultRuleFor(WagerCurrency currency) {
		return switch (currency) {
			case COPPER, IRON, GOLD -> new CurrencyRule(true, null, 1, 576, 5000);
			case EMERALD -> new CurrencyRule(true, -200, 1, 256, 2500);
			case DIAMOND -> new CurrencyRule(true, -125, 1, 32, 256);
			case NETHERITE -> new CurrencyRule(true, +1000, 1, 4, 64);
		};
	}

	public int maxParlayLegs() {
		return maxParlayLegs;
	}

	public CurrencyRule ruleFor(WagerCurrency currency) {
		return currencyRules.getOrDefault(currency, defaultRuleFor(currency));
	}

	public Map<WagerCurrency, CurrencyRule> allRules() {
		return new EnumMap<>(currencyRules);
	}

	public static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve("craftkings.json");
	}

	public static CraftKingsConfig loadOrCreate() {
		Path path = configPath();
		try {
			if (!Files.exists(path)) {
				CraftKingsConfig def = defaults();
				save(path, def);
				instance = def;
				CraftKingsMod.LOGGER.info("Created default CraftKings config at {}", path);
				return def;
			}
			String raw = Files.readString(path);
			CraftKingsConfig loaded = parseJson(raw);
			instance = loaded;
			CraftKingsMod.LOGGER.info("Loaded CraftKings config from {}", path);
			return loaded;
		} catch (Exception e) {
			CraftKingsMod.LOGGER.error("Failed to load CraftKings config ({}), using defaults", e.getMessage());
			instance = defaults();
			return instance;
		}
	}

	public static CraftKingsConfig parseJson(String raw) {
		JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
		int maxLegs = root.has("maxParlayLegs") && root.get("maxParlayLegs").isJsonPrimitive()
				? root.get("maxParlayLegs").getAsInt()
				: 10;

		EnumMap<WagerCurrency, CurrencyRule> rules = new EnumMap<>(WagerCurrency.class);
		JsonObject curObj = root.has("currencies") && root.get("currencies").isJsonObject()
				? root.getAsJsonObject("currencies")
				: new JsonObject();

		for (WagerCurrency currency : WagerCurrency.values()) {
			CurrencyRule def = defaultRuleFor(currency);
			JsonElement el = curObj.get(currency.id());
			if (el != null && el.isJsonObject()) {
				JsonObject o = el.getAsJsonObject();
				boolean enabled = getBool(o, "enabled", def.enabled());
				Integer minOdds = getNullableInt(o, "minAmericanOdds", def.minAmericanOdds());
				int minLegs = Math.max(1, getInt(o, "minLegs", def.minLegs()));
				int maxWager = Math.max(0, getInt(o, "maxWager", def.maxWager()));
				int maxPayout = Math.max(0, getInt(o, "maxPayout", def.maxPayout()));
				rules.put(currency, new CurrencyRule(enabled, minOdds, minLegs, maxWager, maxPayout));
			} else {
				rules.put(currency, def);
			}
		}

		return new CraftKingsConfig(maxLegs, rules);
	}

	public String toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("_comment", "CraftKings server economy config. minAmericanOdds: null = no minimum, e.g. -200, +100, +1000. maxWager/maxPayout: 0 = unlimited. Run /ck reload after editing.");
		root.addProperty("maxParlayLegs", maxParlayLegs);

		JsonObject currencies = new JsonObject();
		for (WagerCurrency currency : WagerCurrency.values()) {
			CurrencyRule rule = ruleFor(currency);
			JsonObject o = new JsonObject();
			o.addProperty("enabled", rule.enabled());
			if (rule.minAmericanOdds() == null) {
				o.add("minAmericanOdds", com.google.gson.JsonNull.INSTANCE);
			} else {
				o.addProperty("minAmericanOdds", rule.minAmericanOdds());
			}
			o.addProperty("minLegs", rule.minLegs());
			o.addProperty("maxWager", rule.maxWager());
			o.addProperty("maxPayout", rule.maxPayout());
			currencies.add(currency.id(), o);
		}
		root.add("currencies", currencies);
		return GSON.toJson(root);
	}

	private static void save(Path path, CraftKingsConfig config) throws Exception {
		Files.createDirectories(path.getParent());
		Files.writeString(path, config.toJson());
	}

	private static boolean getBool(JsonObject obj, String key, boolean fallback) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : fallback;
	}

	private static int getInt(JsonObject obj, String key, int fallback) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsInt() : fallback;
	}

	private static Integer getNullableInt(JsonObject obj, String key, Integer fallback) {
		if (!obj.has(key)) {
			return fallback;
		}
		if (obj.get(key).isJsonNull()) {
			return null;
		}
		if (obj.get(key).isJsonPrimitive()) {
			int v = obj.get(key).getAsInt();
			return v == 0 ? null : v;
		}
		return fallback;
	}
}
