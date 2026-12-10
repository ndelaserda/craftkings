package com.craftkings.sports;

import com.craftkings.CraftKingsMod;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class SportsDataService {
	private static final DateTimeFormatter ESPN_DATE = DateTimeFormatter.BASIC_ISO_DATE;
	private static final long MIN_REFRESH_INTERVAL_MS = 15_000L;
	private static final long AUTO_REFRESH_INTERVAL_MS = 180_000L;

	private final HttpClient httpClient;
	private final ExecutorService executor;
	private final Map<League, List<SportsEvent>> leagueEvents = new EnumMap<>(League.class);
	private final Map<String, SportsEvent> eventsById = new ConcurrentHashMap<>();
	private final Map<String, SportsEvent> customDemoEvents = new ConcurrentHashMap<>();
	private final AtomicBoolean refreshing = new AtomicBoolean(false);
	private volatile long lastRefreshMillis = 0L;
	private volatile String lastStatusMessage = "Fetching live ESPN lines...";

	public SportsDataService() {
		this.executor = Executors.newFixedThreadPool(2, r -> {
			Thread t = new Thread(r, "CraftKings-ESPN");
			t.setDaemon(true);
			return t;
		});
		this.httpClient = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.followRedirects(HttpClient.Redirect.NORMAL)
				.executor(executor)
				.build();
		for (League league : League.values()) {
			leagueEvents.put(league, List.of());
		}
	}

	public CompletableFuture<Boolean> refreshAllAsync(boolean force) {
		long now = System.currentTimeMillis();
		if (!force && (now - lastRefreshMillis) < MIN_REFRESH_INTERVAL_MS) {
			return CompletableFuture.completedFuture(false);
		}
		if (!refreshing.compareAndSet(false, true)) {
			return CompletableFuture.completedFuture(false);
		}

		return CompletableFuture.supplyAsync(() -> {
			int totalLoaded = 0;
			int failures = 0;
			LocalDate today = LocalDate.now(ZoneId.of("America/New_York"));
			List<String> dailyDates = List.of(
					"",
					today.format(ESPN_DATE),
					today.plusDays(1).format(ESPN_DATE)
			);

			for (League league : League.values()) {
				try {
					Map<String, SportsEvent> mergedById = new LinkedHashMap<>();
					List<String> queries = (league == League.NFL) ? List.of("") : dailyDates;
					int querySuccesses = 0;

					for (String dateParam : queries) {
						try {
							String body = fetchUrl(league.scoreboardUrl(dateParam));
							for (SportsEvent ev : EspnParser.parseScoreboard(league, body)) {
								mergedById.put(ev.id(), ev);
							}
							querySuccesses++;
						} catch (Exception inner) {
							CraftKingsMod.LOGGER.debug("ESPN {} query '{}' failed: {}", league.displayName(), dateParam, inner.getMessage());
						}
					}

					if (querySuccesses == 0) {
						throw new IllegalStateException("All ESPN requests failed for " + league.displayName());
					}

					List<SportsEvent> parsed = new ArrayList<>(mergedById.values());
					parsed.sort(java.util.Comparator
							.comparingInt((SportsEvent e) -> switch (e.state()) {
								case PRE -> 0;
								case IN -> 1;
								case POST -> 2;
								case CANCELED -> 3;
							})
							.thenComparing(SportsEvent::startTimeIso));

					synchronized (leagueEvents) {
						leagueEvents.put(league, List.copyOf(parsed));
					}
					for (SportsEvent event : parsed) {
						eventsById.put(event.id(), event);
					}
					totalLoaded += parsed.size();
				} catch (Exception e) {
					failures++;
					CraftKingsMod.LOGGER.warn("Failed to fetch ESPN {} scoreboard: {}", league.displayName(), e.getMessage());
				}
			}

			lastRefreshMillis = System.currentTimeMillis();
			if (totalLoaded > 0) {
				lastStatusMessage = "Live ESPN feed (" + totalLoaded + " games)";
			} else if (failures == League.values().length) {
				lastStatusMessage = "Offline: unable to reach ESPN API";
			} else {
				lastStatusMessage = "No scheduled games right now";
			}
			return totalLoaded > 0;
		}, executor).whenComplete((ok, err) -> refreshing.set(false));
	}

	public boolean isStale() {
		return (System.currentTimeMillis() - lastRefreshMillis) >= AUTO_REFRESH_INTERVAL_MS;
	}

	public boolean isRefreshing() {
		return refreshing.get();
	}

	public String getLastStatusMessage() {
		return lastStatusMessage;
	}

	public long getLastRefreshMillis() {
		return lastRefreshMillis;
	}

	public List<SportsEvent> getEvents(League league) {
		List<SportsEvent> merged = new ArrayList<>();
		for (SportsEvent demo : customDemoEvents.values()) {
			if (demo.league() == league) {
				merged.add(demo);
			}
		}
		synchronized (leagueEvents) {
			merged.addAll(leagueEvents.getOrDefault(league, List.of()));
		}
		return Collections.unmodifiableList(merged);
	}

	public List<SportsEvent> getAllEvents() {
		List<SportsEvent> all = new ArrayList<>();
		for (League league : League.values()) {
			all.addAll(getEvents(league));
		}
		return all;
	}

	public Map<String, SportsEvent> getEventMap() {
		Map<String, SportsEvent> map = new LinkedHashMap<>(eventsById);
		map.putAll(customDemoEvents);
		return map;
	}

	public Optional<SportsEvent> getEventById(String eventId) {
		SportsEvent custom = customDemoEvents.get(eventId);
		if (custom != null) {
			return Optional.of(custom);
		}
		return Optional.ofNullable(eventsById.get(eventId));
	}

	/**
	 * Fetches a single event directly from ESPN's summary endpoint so older Bet Slips
	 * from previous days/weeks can still settle accurately.
	 */
	public CompletableFuture<Optional<SportsEvent>> fetchEventSummaryAsync(League league, String eventId) {
		if (customDemoEvents.containsKey(eventId)) {
			return CompletableFuture.completedFuture(Optional.of(customDemoEvents.get(eventId)));
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				String body = fetchUrl(league.summaryUrl(eventId));
				Optional<SportsEvent> parsed = EspnParser.parseEventSummary(league, body);
				parsed.ifPresent(ev -> eventsById.put(ev.id(), ev));
				return parsed;
			} catch (Exception e) {
				CraftKingsMod.LOGGER.warn("Failed to fetch ESPN summary for {} {}: {}", league.displayName(), eventId, e.getMessage());
				return Optional.empty();
			}
		}, executor);
	}

	public void putDemoEvent(SportsEvent event) {
		customDemoEvents.put(event.id(), event);
	}

	public void clearDemoEvents() {
		customDemoEvents.clear();
	}

	private String fetchUrl(String url) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(12))
				.header("User-Agent", "CraftKings-MinecraftMod/1.0")
				.header("Accept", "application/json")
				.GET()
				.build();
		HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() < 200 || response.statusCode() >= 300) {
			throw new IllegalStateException("HTTP " + response.statusCode() + " from " + url);
		}
		return response.body();
	}

	public void shutdown() {
		executor.shutdownNow();
	}
}
