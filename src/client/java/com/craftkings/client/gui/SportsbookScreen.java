package com.craftkings.client.gui;

import com.craftkings.betting.BetLeg;
import com.craftkings.betting.BetSlip;
import com.craftkings.betting.BettingService;
import com.craftkings.betting.LegStatus;
import com.craftkings.betting.OddsCalculator;
import com.craftkings.betting.SlipStatus;
import com.craftkings.betting.WagerCurrency;
import com.craftkings.config.CraftKingsConfig;
import com.craftkings.network.CraftKingsNetworking;
import com.craftkings.sports.GameOdds;
import com.craftkings.sports.GameState;
import com.craftkings.sports.League;
import com.craftkings.sports.MarketType;
import com.craftkings.sports.SportsEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class SportsbookScreen extends Screen {
	// Palette (CraftKings dark emerald & Vegas gold)
	private static final int COL_BG = 0xF50B1116;
	private static final int COL_HEADER = 0xFF0E241B;
	private static final int COL_PANEL = 0xFF111A21;
	private static final int COL_CARD = 0xFF17222B;
	private static final int COL_CARD_ALT = 0xFF141E26;
	private static final int COL_BORDER = 0xFF263844;
	private static final int COL_GOLD = 0xFFEAB308;
	private static final int COL_GOLD_TEXT = 0xFFFACC15;
	private static final int COL_EMERALD = 0xFF16A34A;
	private static final int COL_EMERALD_DARK = 0xFF14532D;
	private static final int COL_EMERALD_HOVER = 0xFF1E4D33;
	private static final int COL_ODDS_BTN = 0xFF1E2C38;
	private static final int COL_ODDS_HOVER = 0xFF28423B;
	private static final int COL_ODDS_DISABLED = 0xFF131B22;
	private static final int COL_TEXT = 0xFFF1F5F9;
	private static final int COL_MUTED = 0xFF94A3B8;
	private static final int COL_DANGER = 0xFFDC2626;
	private static final int COL_LIVE = 0xFFEF4444;

	private record ClickArea(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private record DraftLeg(
			String eventId,
			League league,
			String matchup,
			MarketType market,
			String selectionLabel,
			double line,
			int americanOdds
	) {
		BetLeg toBetLeg() {
			return new BetLeg(eventId, league, matchup, market, selectionLabel, line, americanOdds, LegStatus.PENDING, "");
		}

		BettingService.LegSelectionRequest toRequest() {
			return new BettingService.LegSelectionRequest(eventId, league, market);
		}
	}

	private String statusBanner = "";
	private String toastMessage = "";
	private boolean toastIsError = false;
	private long toastUntilMs = 0L;

	private List<SportsEvent> allEvents = List.of();
	private Map<WagerCurrency, Integer> balances = new EnumMap<>(WagerCurrency.class);
	private List<BetSlip> playerSlips = List.of();
	private int maxParlayLegs = OddsCalculator.MAX_PARLAY_LEGS;
	private Map<WagerCurrency, CraftKingsConfig.CurrencyRule> currencyRules = CraftKingsConfig.defaults().allRules();

	private League selectedLeague = League.NBA;
	private boolean viewingMyBets = false;

	private final List<DraftLeg> draftLegs = new ArrayList<>();
	private WagerCurrency selectedCurrency = WagerCurrency.DIAMOND;
	private int wagerAmount = 1;

	private int gamesScroll = 0;
	private int slipScroll = 0;
	private int myBetsScroll = 0;

	private final List<ClickArea> clickAreas = new ArrayList<>();

	// Cached layout bounds for wheel scrolling
	private int panelX, panelY, panelW, panelH;
	private int leftX, leftW, rightX, rightW, bodyY, bodyH;

	public SportsbookScreen(CraftKingsNetworking.SportsbookSyncPayload initialPayload) {
		super(Component.literal("CraftKings Sportsbook"));
		applySync(initialPayload);
		pickInitialCurrencyAndLeague();
	}

	private void pickInitialCurrencyAndLeague() {
		// Default to the richest currency the player currently carries
		WagerCurrency[] priority = {
				WagerCurrency.DIAMOND,
				WagerCurrency.EMERALD,
				WagerCurrency.GOLD,
				WagerCurrency.IRON,
				WagerCurrency.COPPER,
				WagerCurrency.NETHERITE
		};
		for (WagerCurrency c : priority) {
			if (ruleFor(c).enabled() && balances.getOrDefault(c, 0) > 0) {
				selectedCurrency = c;
				break;
			}
		}
		// Pick first league that currently has games
		for (League l : League.values()) {
			if (!eventsForLeague(l).isEmpty()) {
				selectedLeague = l;
				break;
			}
		}
	}

	public void applySync(CraftKingsNetworking.SportsbookSyncPayload payload) {
		this.statusBanner = payload.statusBanner();
		this.allEvents = payload.events();
		this.balances = new EnumMap<>(WagerCurrency.class);
		this.balances.putAll(payload.balances());
		this.playerSlips = payload.playerSlips();
		this.maxParlayLegs = Math.max(1, payload.maxParlayLegs());
		this.currencyRules = new EnumMap<>(WagerCurrency.class);
		this.currencyRules.putAll(payload.currencyRules());

		if (payload.toastMessage() != null && !payload.toastMessage().isBlank()) {
			this.toastMessage = payload.toastMessage();
			this.toastIsError = payload.toastIsError();
			this.toastUntilMs = System.currentTimeMillis() + 6500L;
			if (!payload.toastIsError() && payload.toastMessage().startsWith("Placed ")) {
				draftLegs.clear();
				slipScroll = 0;
			}
		}

		clampWagerAmount();
	}

	private CraftKingsConfig.CurrencyRule ruleFor(WagerCurrency currency) {
		return currencyRules.getOrDefault(currency, CraftKingsConfig.defaultRuleFor(currency));
	}

	private int effectiveMaxWager() {
		int bal = currentBalance();
		int cap = ruleFor(selectedCurrency).maxWager();
		if (cap > 0) {
			return bal > 0 ? Math.min(bal, cap) : cap;
		}
		return Math.max(1, bal);
	}

	private void clampWagerAmount() {
		int cap = ruleFor(selectedCurrency).maxWager();
		int bal = currentBalance();
		int maxAllowed = bal > 0 ? (cap > 0 ? Math.min(bal, cap) : bal) : (cap > 0 ? cap : 1);
		if (wagerAmount > maxAllowed) {
			wagerAmount = maxAllowed;
		}
		if (wagerAmount < 1) {
			wagerAmount = 1;
		}
	}

	private int currentBalance() {
		return balances.getOrDefault(selectedCurrency, 0);
	}

	private List<SportsEvent> eventsForLeague(League league) {
		List<SportsEvent> out = new ArrayList<>();
		for (SportsEvent e : allEvents) {
			if (e.league() == league) {
				out.add(e);
			}
		}
		return out;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		clickAreas.clear();

		// Dimmed backdrop
		g.fill(0, 0, this.width, this.height, 0xB805080B);

		panelW = Math.min(this.width - 16, 540);
		panelH = Math.min(this.height - 16, 320);
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		// Main frame & gold border
		g.fill(panelX, panelY, panelX + panelW, panelY + panelH, COL_BG);
		g.outline(panelX, panelY, panelW, panelH, COL_GOLD);

		renderHeader(g, mouseX, mouseY);
		renderTabs(g, mouseX, mouseY);

		int footerH = hasActiveToast() ? 18 : 0;
		bodyY = panelY + 50;
		bodyH = panelH - 54 - footerH;

		if (viewingMyBets) {
			renderMyBetsView(g, mouseX, mouseY);
		} else {
			leftX = panelX + 6;
			rightW = Math.min(186, Math.max(152, (int) (panelW * 0.36f)));
			leftW = panelW - rightW - 16;
			rightX = leftX + leftW + 4;

			renderGamesBoard(g, mouseX, mouseY);
			renderBetSlipPanel(g, mouseX, mouseY);
		}

		if (hasActiveToast()) {
			int ty = panelY + panelH - 18;
			int bg = toastIsError ? 0xFF7F1D1D : 0xFF14532D;
			g.fill(panelX + 1, ty, panelX + panelW - 1, panelY + panelH - 1, bg);
			String clipped = font.plainSubstrByWidth(toastMessage, panelW - 14);
			g.centeredText(font, clipped, panelX + panelW / 2, ty + 5, 0xFFFFFFFF);
		}
	}

	private void renderHeader(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + 25, COL_HEADER);
		g.fill(panelX + 1, panelY + 25, panelX + panelW - 1, panelY + 26, COL_GOLD);

		g.text(font, "★ CRAFTKINGS SPORTSBOOK", panelX + 8, panelY + 9, COL_GOLD_TEXT);

		// Close button [X]
		int closeW = 18;
		int closeX = panelX + panelW - closeW - 5;
		int closeY = panelY + 5;
		boolean closeHover = isHovered(mouseX, mouseY, closeX, closeY, closeW, 16);
		g.fill(closeX, closeY, closeX + closeW, closeY + 16, closeHover ? COL_DANGER : 0xFF1F2937);
		g.centeredText(font, "X", closeX + closeW / 2, closeY + 4, COL_TEXT);
		addClick(closeX, closeY, closeW, 16, this::onClose);

		// Refresh button
		int refW = 54;
		int refX = closeX - refW - 4;
		boolean refHover = isHovered(mouseX, mouseY, refX, closeY, refW, 16);
		g.fill(refX, closeY, refX + refW, closeY + 16, refHover ? COL_EMERALD : 0xFF1C382A);
		g.outline(refX, closeY, refW, 16, COL_EMERALD);
		g.centeredText(font, "↻ Refresh", refX + refW / 2, closeY + 4, COL_TEXT);
		addClick(refX, closeY, refW, 16, () -> {
			playClick();
			ClientPlayNetworking.send(new CraftKingsNetworking.RefreshOddsPayload());
		});

		// Status pill between title and refresh button
		int statusMaxW = refX - (panelX + 150);
		if (statusMaxW > 40 && statusBanner != null && !statusBanner.isBlank()) {
			String clipped = font.plainSubstrByWidth(statusBanner, statusMaxW);
			g.text(font, clipped, refX - font.width(clipped) - 8, panelY + 9, COL_MUTED);
		}
	}

	private void renderTabs(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int tabY = panelY + 28;
		int tabH = 19;
		int x = panelX + 6;

		for (League league : League.values()) {
			int count = eventsForLeague(league).size();
			String label = league.displayName() + " (" + count + ")";
			int tabW = Math.max(46, font.width(label) + 12);
			boolean active = !viewingMyBets && selectedLeague == league;
			boolean hover = isHovered(mouseX, mouseY, x, tabY, tabW, tabH);

			int bg = active ? COL_EMERALD_DARK : (hover ? 0xFF1E293B : COL_PANEL);
			g.fill(x, tabY, x + tabW, tabY + tabH, bg);
			if (active) {
				g.fill(x, tabY + tabH - 2, x + tabW, tabY + tabH, COL_GOLD);
			} else {
				g.outline(x, tabY, tabW, tabH, COL_BORDER);
			}
			g.centeredText(font, label, x + tabW / 2, tabY + 6, active ? COL_GOLD_TEXT : COL_TEXT);

			League target = league;
			addClick(x, tabY, tabW, tabH, () -> {
				playClick();
				viewingMyBets = false;
				selectedLeague = target;
				gamesScroll = 0;
			});
			x += tabW + 4;
		}

		// MY BETS tab aligned right
		long claimable = playerSlips.stream().filter(s -> s.status().isClaimable()).count();
		String betsLabel = claimable > 0
				? "MY BETS (" + playerSlips.size() + " • " + claimable + " READY!)"
				: "MY BETS (" + playerSlips.size() + ")";
		int betsW = Math.max(76, font.width(betsLabel) + 14);
		int betsX = panelX + panelW - betsW - 6;
		boolean betsHover = isHovered(mouseX, mouseY, betsX, tabY, betsW, tabH);

		int betsBg = viewingMyBets ? COL_EMERALD_DARK : (claimable > 0 ? 0xFF1E3A1E : (betsHover ? 0xFF1E293B : COL_PANEL));
		g.fill(betsX, tabY, betsX + betsW, tabY + tabH, betsBg);
		if (viewingMyBets) {
			g.fill(betsX, tabY + tabH - 2, betsX + betsW, tabY + tabH, COL_GOLD);
		} else {
			g.outline(betsX, tabY, betsW, tabH, claimable > 0 ? COL_EMERALD : COL_BORDER);
		}
		g.centeredText(font, betsLabel, betsX + betsW / 2, tabY + 6,
				viewingMyBets ? COL_GOLD_TEXT : (claimable > 0 ? 0xFF4ADE80 : COL_TEXT));
		addClick(betsX, tabY, betsW, tabH, () -> {
			playClick();
			viewingMyBets = true;
			myBetsScroll = 0;
		});
	}

	private void renderGamesBoard(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.fill(leftX, bodyY, leftX + leftW, bodyY + bodyH, COL_PANEL);
		g.outline(leftX, bodyY, leftW, bodyH, COL_BORDER);

		// Column headers
		int colHeaderH = 14;
		g.fill(leftX + 1, bodyY + 1, leftX + leftW - 1, bodyY + colHeaderH, 0xFF0D151B);

		int oddsGridW = Math.min(186, Math.max(138, (int) (leftW * 0.56f)));
		int infoW = leftW - oddsGridW - 10;
		int gridStartX = leftX + infoW + 6;
		int cellW = (oddsGridW - 4) / 3;

		g.text(font, selectedLeague.displayName() + " MATCHUPS", leftX + 6, bodyY + 3, COL_MUTED);
		g.centeredText(font, "ML", gridStartX + cellW / 2, bodyY + 3, COL_MUTED);
		g.centeredText(font, "SPREAD", gridStartX + cellW + 2 + cellW / 2, bodyY + 3, COL_MUTED);
		g.centeredText(font, "TOTAL", gridStartX + (cellW + 2) * 2 + cellW / 2, bodyY + 3, COL_MUTED);

		List<SportsEvent> events = eventsForLeague(selectedLeague);
		int listTop = bodyY + colHeaderH + 2;
		int listH = bodyH - colHeaderH - 4;

		if (events.isEmpty()) {
			g.centeredText(font, "No " + selectedLeague.displayName() + " games currently listed.", leftX + leftW / 2, listTop + 26, COL_MUTED);
			g.centeredText(font, "Click 'Refresh' or switch leagues above.", leftX + leftW / 2, listTop + 40, 0xFF64748B);
			return;
		}

		int cardH = 44;
		int gap = 3;
		int totalContentH = events.size() * (cardH + gap);
		int maxScroll = Math.max(0, totalContentH - listH);
		gamesScroll = Math.max(0, Math.min(gamesScroll, maxScroll));

		g.enableScissor(leftX + 2, listTop, leftX + leftW - 2, listTop + listH);

		for (int i = 0; i < events.size(); i++) {
			SportsEvent ev = events.get(i);
			int cy = listTop + i * (cardH + gap) - gamesScroll;
			if (cy + cardH < listTop || cy > listTop + listH) {
				continue;
			}

			int cardBg = (i % 2 == 0) ? COL_CARD : COL_CARD_ALT;
			g.fill(leftX + 3, cy, leftX + leftW - 3, cy + cardH, cardBg);
			g.outline(leftX + 3, cy, leftW - 6, cardH, COL_BORDER);

			// Left team info
			String awayLine = ev.state() == GameState.PRE ? ev.awayAbbr() : ev.awayAbbr() + "  " + ev.awayScore();
			String homeLine = ev.state() == GameState.PRE ? ev.homeAbbr() : ev.homeAbbr() + "  " + ev.homeScore();
			g.text(font, font.plainSubstrByWidth(awayLine + " " + shortNickname(ev.awayName()), infoW - 4), leftX + 7, cy + 5, COL_TEXT);
			g.text(font, font.plainSubstrByWidth(homeLine + " " + shortNickname(ev.homeName()), infoW - 4), leftX + 7, cy + 17, COL_TEXT);

			int statusColor = switch (ev.state()) {
				case PRE -> 0xFF38BDF8;
				case IN -> COL_LIVE;
				case POST -> 0xFF94A3B8;
				case CANCELED -> 0xFFF97316;
			};
			String statusText = ev.state() == GameState.IN ? "● LIVE " + ev.statusDetail() : ev.statusDetail();
			g.text(font, font.plainSubstrByWidth(statusText, infoW - 4), leftX + 7, cy + 31, statusColor);

			if (ev.state() == GameState.PRE) {
				GameOdds o = ev.odds() != null ? ev.odds() : GameOdds.EMPTY;
				int row1Y = cy + 3;
				int row2Y = cy + 23;
				int cellH = 18;

				// Row 1: Away ML, Away Spread, Over
				renderOddsCell(g, mouseX, mouseY, ev, MarketType.AWAY_ML,
						o.awayMoneyline() != null ? OddsCalculator.formatAmerican(o.awayMoneyline()) : "--",
						null, gridStartX, row1Y, cellW, cellH, listTop, listTop + listH);
				renderOddsCell(g, mouseX, mouseY, ev, MarketType.AWAY_SPREAD,
						o.awaySpread() != null ? SportsEvent.formatSignedLine(o.awaySpread()) : "--",
						o.awaySpreadOdds() != null ? OddsCalculator.formatAmerican(o.awaySpreadOdds()) : null,
						gridStartX + cellW + 2, row1Y, cellW, cellH, listTop, listTop + listH);
				renderOddsCell(g, mouseX, mouseY, ev, MarketType.OVER,
						o.overUnder() != null ? "O " + SportsEvent.formatUnsignedLine(o.overUnder()) : "--",
						o.overOdds() != null ? OddsCalculator.formatAmerican(o.overOdds()) : null,
						gridStartX + (cellW + 2) * 2, row1Y, cellW, cellH, listTop, listTop + listH);

				// Row 2: Home ML, Home Spread, Under
				renderOddsCell(g, mouseX, mouseY, ev, MarketType.HOME_ML,
						o.homeMoneyline() != null ? OddsCalculator.formatAmerican(o.homeMoneyline()) : "--",
						null, gridStartX, row2Y, cellW, cellH, listTop, listTop + listH);
				renderOddsCell(g, mouseX, mouseY, ev, MarketType.HOME_SPREAD,
						o.homeSpread() != null ? SportsEvent.formatSignedLine(o.homeSpread()) : "--",
						o.homeSpreadOdds() != null ? OddsCalculator.formatAmerican(o.homeSpreadOdds()) : null,
						gridStartX + cellW + 2, row2Y, cellW, cellH, listTop, listTop + listH);
				renderOddsCell(g, mouseX, mouseY, ev, MarketType.UNDER,
						o.overUnder() != null ? "U " + SportsEvent.formatUnsignedLine(o.overUnder()) : "--",
						o.underOdds() != null ? OddsCalculator.formatAmerican(o.underOdds()) : null,
						gridStartX + (cellW + 2) * 2, row2Y, cellW, cellH, listTop, listTop + listH);
			} else {
				// Locked live/final badge
				g.fill(gridStartX, cy + 8, gridStartX + oddsGridW - 2, cy + 36, 0xFF0E151B);
				g.outline(gridStartX, cy + 8, oddsGridW - 2, 28, COL_BORDER);
				String scoreStr = ev.awayAbbr() + " " + ev.awayScore() + "  -  " + ev.homeAbbr() + " " + ev.homeScore();
				g.centeredText(font, scoreStr, gridStartX + oddsGridW / 2, cy + 14, COL_GOLD_TEXT);
				g.centeredText(font, ev.state() == GameState.IN ? "BETTING LOCKED (LIVE)" : "FINAL SCORE",
						gridStartX + oddsGridW / 2, cy + 25, COL_MUTED);
			}
		}

		g.disableScissor();

		if (maxScroll > 0) {
			renderScrollbar(g, leftX + leftW - 3, listTop, listH, gamesScroll, maxScroll);
		}
	}

	private void renderOddsCell(
			GuiGraphicsExtractor g,
			int mouseX,
			int mouseY,
			SportsEvent event,
			MarketType market,
			String topText,
			String subText,
			int x,
			int y,
			int w,
			int h,
			int clipTop,
			int clipBottom
	) {
		boolean available = event.odds() != null && event.odds().isAvailable(market);
		boolean selected = isLegSelected(event.id(), market);
		boolean visible = y + h > clipTop && y < clipBottom;
		boolean hover = available && visible && isHovered(mouseX, mouseY, x, y, w, h) && mouseY >= clipTop && mouseY < clipBottom;

		int bg = !available ? COL_ODDS_DISABLED : (selected ? COL_EMERALD : (hover ? COL_ODDS_HOVER : COL_ODDS_BTN));
		g.fill(x, y, x + w, y + h, bg);
		if (selected) {
			g.outline(x, y, w, h, COL_GOLD);
		} else if (hover) {
			g.outline(x, y, w, h, COL_EMERALD);
		}

		int textCol = !available ? 0xFF475569 : (selected ? 0xFFFFFFFF : COL_TEXT);
		if (subText == null) {
			g.centeredText(font, font.plainSubstrByWidth(topText, w - 2), x + w / 2, y + 5, textCol);
		} else {
			String compact = topText + " " + subText;
			if (font.width(compact) <= w - 2) {
				g.centeredText(font, compact, x + w / 2, y + 5, textCol);
			} else {
				g.centeredText(font, font.plainSubstrByWidth(topText, w - 2), x + w / 2, y + 1, textCol);
				g.centeredText(font, font.plainSubstrByWidth(subText, w - 2), x + w / 2, y + 10, selected ? COL_GOLD_TEXT : 0xFF86EFAC);
			}
		}

		if (available && visible) {
			int hitTop = Math.max(y, clipTop);
			int hitBottom = Math.min(y + h, clipBottom);
			if (hitBottom > hitTop) {
				addClick(x, hitTop, w, hitBottom - hitTop, () -> {
					playClick();
					toggleDraftLeg(event, market);
				});
			}
		}
	}

	private void renderBetSlipPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.fill(rightX, bodyY, rightX + rightW, bodyY + bodyH, COL_PANEL);
		g.outline(rightX, bodyY, rightW, bodyH, draftLegs.isEmpty() ? COL_BORDER : COL_GOLD);

		// Slip Header
		g.fill(rightX + 1, bodyY + 1, rightX + rightW - 1, bodyY + 20, COL_HEADER);
		String title = draftLegs.size() <= 1 ? "BET SLIP" : draftLegs.size() + "-LEG PARLAY";
		g.text(font, title, rightX + 6, bodyY + 6, COL_GOLD_TEXT);

		if (!draftLegs.isEmpty()) {
			List<BetLeg> previewLegs = draftLegs.stream().map(DraftLeg::toBetLeg).toList();
			int combined = OddsCalculator.parlayAmericanOdds(previewLegs);
			String oddsStr = OddsCalculator.formatAmerican(combined);
			int clearW = 30;
			int clearX = rightX + rightW - clearW - 4;
			boolean clearHover = isHovered(mouseX, mouseY, clearX, bodyY + 4, clearW, 13);
			g.fill(clearX, bodyY + 4, clearX + clearW, bodyY + 17, clearHover ? COL_DANGER : 0xFF2B1C1F);
			g.centeredText(font, "Clear", clearX + clearW / 2, bodyY + 7, COL_TEXT);
			addClick(clearX, bodyY + 4, clearW, 13, () -> {
				playClick();
				draftLegs.clear();
				slipScroll = 0;
			});

			g.text(font, oddsStr, clearX - font.width(oddsStr) - 5, bodyY + 6, 0xFF4ADE80);
		}

		// Bottom wager box (fixed height 104px to show currency limits cleanly)
		int wagerBoxH = 104;
		int wagerY = bodyY + bodyH - wagerBoxH;
		int legsTop = bodyY + 22;
		int legsH = Math.max(24, wagerY - legsTop - 2);

		// Draft legs list
		if (draftLegs.isEmpty()) {
			g.centeredText(font, "Click any odds on the left", rightX + rightW / 2, legsTop + 16, COL_MUTED);
			g.centeredText(font, "to build a Single or Parlay!", rightX + rightW / 2, legsTop + 29, 0xFF64748B);
		} else {
			int legRowH = 26;
			int maxScroll = Math.max(0, draftLegs.size() * (legRowH + 2) - legsH);
			slipScroll = Math.max(0, Math.min(slipScroll, maxScroll));

			g.enableScissor(rightX + 2, legsTop, rightX + rightW - 2, legsTop + legsH);
			for (int i = 0; i < draftLegs.size(); i++) {
				DraftLeg leg = draftLegs.get(i);
				int ly = legsTop + i * (legRowH + 2) - slipScroll;
				if (ly + legRowH < legsTop || ly > legsTop + legsH) {
					continue;
				}
				g.fill(rightX + 4, ly, rightX + rightW - 4, ly + legRowH, COL_CARD);
				g.outline(rightX + 4, ly, rightW - 8, legRowH, COL_BORDER);

				String line1 = leg.selectionLabel() + " (" + OddsCalculator.formatAmerican(leg.americanOdds()) + ")";
				g.text(font, font.plainSubstrByWidth(line1, rightW - 28), rightX + 8, ly + 4, COL_GOLD_TEXT);
				g.text(font, font.plainSubstrByWidth(leg.league().displayName() + " • " + leg.matchup(), rightW - 28), rightX + 8, ly + 15, COL_MUTED);

				// Remove [x]
				int rx = rightX + rightW - 18;
				int ry = ly + 5;
				boolean rHover = isHovered(mouseX, mouseY, rx, ry, 12, 12) && mouseY >= legsTop && mouseY < legsTop + legsH;
				g.fill(rx, ry, rx + 12, ry + 12, rHover ? COL_DANGER : 0xFF283542);
				g.centeredText(font, "x", rx + 6, ry + 2, COL_TEXT);
				int idx = i;
				int hitTop = Math.max(ry, legsTop);
				int hitBot = Math.min(ry + 12, legsTop + legsH);
				if (hitBot > hitTop) {
					addClick(rx, hitTop, 12, hitBot - hitTop, () -> {
						playClick();
						if (idx < draftLegs.size()) {
							draftLegs.remove(idx);
						}
					});
				}
			}
			g.disableScissor();
		}

		// Wager section divider & controls
		g.fill(rightX + 1, wagerY, rightX + rightW - 1, bodyY + bodyH - 1, 0xFF0D161C);
		g.fill(rightX + 1, wagerY, rightX + rightW - 1, wagerY + 1, COL_BORDER);

		// Row 1: Currency selector with real Minecraft item icon!
		CraftKingsConfig.CurrencyRule rule = ruleFor(selectedCurrency);
		int curY = wagerY + 4;
		renderSmallBtn(g, mouseX, mouseY, rightX + 5, curY, 16, 16, "<", () -> cycleCurrency(-1));
		renderSmallBtn(g, mouseX, mouseY, rightX + rightW - 21, curY, 16, 16, ">", () -> cycleCurrency(1));

		g.item(new ItemStack(selectedCurrency.baseItem()), rightX + 24, curY);
		int bal = currentBalance();
		g.text(font, selectedCurrency.pluralName(), rightX + 43, curY + 1, selectedCurrency.color());
		String haveLine = rule.enabled() ? "Have: " + bal : "DISABLED ON SERVER";
		g.text(font, haveLine, rightX + 43, curY + 10, !rule.enabled() ? 0xFFEF4444 : (bal > 0 ? COL_MUTED : 0xFFEF4444));

		// Row 1.5: Per-currency limits pill (Min Odds & Max Wager)
		int limitY = wagerY + 23;
		List<BetLeg> previewLegs = draftLegs.stream().map(DraftLeg::toBetLeg).toList();
		int combinedOdds = draftLegs.isEmpty() ? 0 : OddsCalculator.parlayAmericanOdds(previewLegs);
		boolean meetsOdds = draftLegs.isEmpty() || rule.meetsOdds(combinedOdds);
		boolean meetsLegs = draftLegs.isEmpty() || draftLegs.size() >= rule.minLegs();
		boolean withinMaxWager = rule.maxWager() <= 0 || wagerAmount <= rule.maxWager();

		StringBuilder limits = new StringBuilder();
		if (rule.hasMinOdds()) {
			limits.append("Min ").append(OddsCalculator.formatAmerican(rule.minAmericanOdds()));
		}
		if (rule.minLegs() > 1) {
			if (!limits.isEmpty()) limits.append(" • ");
			limits.append(rule.minLegs()).append("+ legs");
		}
		if (rule.maxWager() > 0) {
			if (!limits.isEmpty()) limits.append(" • ");
			limits.append("Max ").append(rule.maxWager());
		}
		String limitText = limits.isEmpty() ? "No min odds • Standard limits" : limits.toString();
		int limitCol = (!rule.enabled() || !meetsOdds || !meetsLegs || !withinMaxWager) ? 0xFFF59E0B : COL_MUTED;
		g.centeredText(font, font.plainSubstrByWidth(limitText, rightW - 10), rightX + rightW / 2, limitY, limitCol);

		// Row 2: Wager amount controls
		int amtY = wagerY + 35;
		int btnW = 20;
		renderSmallBtn(g, mouseX, mouseY, rightX + 5, amtY, btnW, 15, "-5", () -> adjustWager(-5));
		renderSmallBtn(g, mouseX, mouseY, rightX + 27, amtY, 16, 15, "-", () -> adjustWager(-1));

		int maxBtnW = 26;
		int maxBtnX = rightX + rightW - maxBtnW - 5;
		int plus5X = maxBtnX - btnW - 2;
		int plus1X = plus5X - 18;
		renderSmallBtn(g, mouseX, mouseY, plus1X, amtY, 16, 15, "+", () -> adjustWager(1));
		renderSmallBtn(g, mouseX, mouseY, plus5X, amtY, btnW, 15, "+5", () -> adjustWager(5));
		renderSmallBtn(g, mouseX, mouseY, maxBtnX, amtY, maxBtnW, 15, "MAX", () -> {
			int cap = rule.maxWager();
			int avail = currentBalance();
			if (avail > 0) {
				wagerAmount = cap > 0 ? Math.min(avail, cap) : avail;
			}
		});

		int boxX = rightX + 45;
		int boxW = Math.max(20, plus1X - boxX - 2);
		g.fill(boxX, amtY, boxX + boxW, amtY + 15, 0xFF0A0F14);
		g.outline(boxX, amtY, boxW, 15, withinMaxWager ? COL_BORDER : COL_DANGER);
		g.centeredText(font, Integer.toString(wagerAmount), boxX + boxW / 2, amtY + 4, COL_GOLD_TEXT);

		// Row 3: Projected payout summary (using exact server floor math + maxPayout cap)
		int payY = wagerY + 56;
		int payout = OddsCalculator.calculateProjectedPayout(wagerAmount, previewLegs, rule.effectiveMaxPayout());
		boolean hasProfit = !draftLegs.isEmpty() && OddsCalculator.hasRealProfit(wagerAmount, previewLegs) && payout > wagerAmount;
		double dec = OddsCalculator.parlayDecimalOdds(previewLegs);
		String payoutLine = draftLegs.isEmpty()
				? "Payout: --"
				: "Win: " + selectedCurrency.formatAmount(payout) + String.format(java.util.Locale.US, " (%.2fx)", dec);
		g.centeredText(font, font.plainSubstrByWidth(payoutLine, rightW - 10), rightX + rightW / 2, payY,
				hasProfit ? 0xFF4ADE80 : 0xFFF59E0B);

		// Row 4: PLACE BET button
		int placeY = wagerY + 73;
		int placeH = 22;
		boolean canPlace = rule.enabled()
				&& !draftLegs.isEmpty()
				&& wagerAmount > 0
				&& bal >= wagerAmount
				&& withinMaxWager
				&& meetsOdds
				&& meetsLegs
				&& hasProfit;
		boolean placeHover = canPlace && isHovered(mouseX, mouseY, rightX + 6, placeY, rightW - 12, placeH);

		int placeBg = !canPlace ? 0xFF1E293B : (placeHover ? 0xFF22C55E : COL_EMERALD);
		g.fill(rightX + 6, placeY, rightX + rightW - 6, placeY + placeH, placeBg);
		if (canPlace) {
			g.outline(rightX + 6, placeY, rightW - 12, placeH, COL_GOLD);
		}

		String placeLabel;
		if (!rule.enabled()) {
			placeLabel = selectedCurrency.pluralName().toUpperCase() + " DISABLED";
		} else if (draftLegs.isEmpty()) {
			placeLabel = "SELECT LEGS TO BET";
		} else if (!meetsLegs) {
			placeLabel = "NEED " + rule.minLegs() + "+ PARLAY LEGS";
		} else if (!meetsOdds) {
			placeLabel = "NEED " + OddsCalculator.formatAmerican(rule.minAmericanOdds()) + " MIN ODDS";
		} else if (!withinMaxWager) {
			placeLabel = "MAX WAGER: " + rule.maxWager();
		} else if (bal < wagerAmount) {
			placeLabel = "NOT ENOUGH " + selectedCurrency.pluralName().toUpperCase();
		} else if (!hasProfit) {
			placeLabel = "WAGER TOO SMALL (0 PROFIT)";
		} else {
			placeLabel = "★ PLACE BET ★";
		}

		g.centeredText(font, font.plainSubstrByWidth(placeLabel, rightW - 14), rightX + rightW / 2, placeY + 7,
				canPlace ? 0xFFFFFFFF : 0xFF94A3B8);

		if (canPlace) {
			addClick(rightX + 6, placeY, rightW - 12, placeH, () -> {
				playClick();
				List<BettingService.LegSelectionRequest> reqs = draftLegs.stream().map(DraftLeg::toRequest).toList();
				ClientPlayNetworking.send(new CraftKingsNetworking.PlaceBetPayload(selectedCurrency, wagerAmount, reqs));
			});
		}
	}

	private void renderMyBetsView(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int vx = panelX + 6;
		int vw = panelW - 12;
		g.fill(vx, bodyY, vx + vw, bodyY + bodyH, COL_PANEL);
		g.outline(vx, bodyY, vw, bodyH, COL_BORDER);

		if (playerSlips.isEmpty()) {
			g.centeredText(font, "You haven't placed any CraftKings bets yet!", vx + vw / 2, bodyY + 42, COL_TEXT);
			g.centeredText(font, "Pick a league tab above to build your first single or parlay.", vx + vw / 2, bodyY + 56, COL_MUTED);
			return;
		}

		int totalH = 0;
		List<Integer> heights = new ArrayList<>(playerSlips.size());
		for (BetSlip slip : playerSlips) {
			int h = 34 + slip.legs().size() * 12;
			heights.add(h);
			totalH += h + 5;
		}
		int maxScroll = Math.max(0, totalH - (bodyH - 8));
		myBetsScroll = Math.max(0, Math.min(myBetsScroll, maxScroll));

		int clipTop = bodyY + 4;
		int clipBottom = bodyY + bodyH - 4;
		g.enableScissor(vx + 2, clipTop, vx + vw - 2, clipBottom);

		Map<String, SportsEvent> eventById = new HashMap<>(allEvents.size());
		for (SportsEvent ev : allEvents) {
			eventById.put(ev.id(), ev);
		}

		int y = clipTop - myBetsScroll;
		for (int i = 0; i < playerSlips.size(); i++) {
			BetSlip slip = playerSlips.get(i);
			int h = heights.get(i);
			if (y + h >= clipTop && y <= clipBottom) {
				g.fill(vx + 5, y, vx + vw - 7, y + h, COL_CARD);
				int borderCol = slip.status().isClaimable() ? COL_EMERALD : COL_BORDER;
				g.outline(vx + 5, y, vw - 12, h, borderCol);

				// Header row
				String header = "#" + slip.shortCode() + "  " + slip.betTypeTitle()
						+ " (" + OddsCalculator.formatAmerican(slip.combinedAmericanOdds()) + ")";
				g.text(font, header, vx + 10, y + 6, COL_GOLD_TEXT);

				String statusText = "[" + slip.status().label() + "]";
				g.text(font, statusText, vx + 14 + font.width(header), y + 6, slip.status().color());

				// Currency icon + wager -> payout/refund
				g.item(new ItemStack(slip.currency().baseItem()), vx + 10, y + 17);
				String moneyText = slip.status() == SlipStatus.CANCELED
						? "Refunded: " + slip.currency().formatAmount(slip.wagerAmount()) + " (1:1)"
						: "Wager: " + slip.currency().formatAmount(slip.wagerAmount())
								+ "   →   Payout: " + slip.currency().formatAmount(slip.projectedPayout());
				g.text(font, moneyText, vx + 29, y + 21, COL_TEXT);

				// Action button: Claim Payout (WON/PUSH) OR Cancel & Refund (pre-game PENDING)
				if (slip.status().isClaimable()) {
					int btnW = 92;
					int btnH = 18;
					int bx = vx + vw - btnW - 14;
					int by = y + 6;
					boolean hover = isHovered(mouseX, mouseY, bx, by, btnW, btnH) && mouseY >= clipTop && mouseY < clipBottom;
					g.fill(bx, by, bx + btnW, by + btnH, hover ? 0xFF22C55E : COL_EMERALD);
					g.outline(bx, by, btnW, btnH, COL_GOLD);
					g.centeredText(font, "★ CLAIM PAYOUT", bx + btnW / 2, by + 5, 0xFFFFFFFF);
					UUID slipId = slip.slipId();
					int hitTop = Math.max(by, clipTop);
					int hitBot = Math.min(by + btnH, clipBottom);
					if (hitBot > hitTop) {
						addClick(bx, hitTop, btnW, hitBot - hitTop, () -> {
							playClick();
							ClientPlayNetworking.send(new CraftKingsNetworking.ClaimSlipPayload(slipId));
						});
					}
				} else if (slip.canCancel(eventById)) {
					int btnW = 96;
					int btnH = 18;
					int bx = vx + vw - btnW - 14;
					int by = y + 6;
					boolean hover = isHovered(mouseX, mouseY, bx, by, btnW, btnH) && mouseY >= clipTop && mouseY < clipBottom;
					g.fill(bx, by, bx + btnW, by + btnH, hover ? COL_DANGER : 0xFF451A1A);
					g.outline(bx, by, btnW, btnH, 0xFFF87171);
					g.centeredText(font, "CANCEL & REFUND", bx + btnW / 2, by + 5, 0xFFFFFFFF);
					UUID slipId = slip.slipId();
					int hitTop = Math.max(by, clipTop);
					int hitBot = Math.min(by + btnH, clipBottom);
					if (hitBot > hitTop) {
						addClick(bx, hitTop, btnW, hitBot - hitTop, () -> {
							playClick();
							ClientPlayNetworking.send(new CraftKingsNetworking.CancelSlipPayload(slipId));
						});
					}
				}

				// Legs breakdown
				int ly = y + 34;
				for (BetLeg leg : slip.legs()) {
					String tag = switch (leg.status()) {
						case PENDING -> "[*]";
						case WON -> "[W]";
						case LOST -> "[L]";
						case PUSH -> "[P]";
					};
					String legText = tag + " " + leg.league().displayName() + " " + leg.selectionLabel()
							+ " (" + OddsCalculator.formatAmerican(leg.americanOdds()) + ") — " + leg.matchup()
							+ (leg.finalScoreText().isBlank() ? "" : " • " + leg.finalScoreText());
					g.text(font, font.plainSubstrByWidth(legText, vw - 26), vx + 12, ly, leg.status().color());
					ly += 12;
				}
			}
			y += h + 5;
		}

		g.disableScissor();

		if (maxScroll > 0) {
			renderScrollbar(g, vx + vw - 4, clipTop, clipBottom - clipTop, myBetsScroll, maxScroll);
		}
	}

	private void renderSmallBtn(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int w, int h, String label, Runnable action) {
		boolean hover = isHovered(mouseX, mouseY, x, y, w, h);
		g.fill(x, y, x + w, y + h, hover ? COL_EMERALD_HOVER : COL_ODDS_BTN);
		g.outline(x, y, w, h, hover ? COL_EMERALD : COL_BORDER);
		g.centeredText(font, label, x + w / 2, y + (h - 8) / 2, COL_TEXT);
		addClick(x, y, w, h, () -> {
			playClick();
			action.run();
		});
	}

	private void renderScrollbar(GuiGraphicsExtractor g, int x, int top, int height, int scroll, int maxScroll) {
		g.fill(x, top, x + 2, top + height, 0xFF1E293B);
		int thumbH = Math.max(16, (int) (height * (height / (double) (height + maxScroll))));
		int thumbY = top + (int) ((height - thumbH) * (scroll / (double) maxScroll));
		g.fill(x, thumbY, x + 2, thumbY + thumbH, COL_GOLD);
	}

	private void toggleDraftLeg(SportsEvent event, MarketType market) {
		// Remove if exact same leg already present
		for (int i = 0; i < draftLegs.size(); i++) {
			DraftLeg existing = draftLegs.get(i);
			if (existing.eventId().equals(event.id()) && existing.market() == market) {
				draftLegs.remove(i);
				return;
			}
		}

		// Replace any conflicting leg in the same game + market group (e.g., switching Away ML -> Home ML)
		draftLegs.removeIf(l -> l.eventId().equals(event.id()) && l.market().group() == market.group());

		if (draftLegs.size() >= maxParlayLegs) {
			showLocalToast("Max " + maxParlayLegs + " legs per parlay!", true);
			return;
		}

		Integer odds = event.odds().oddsFor(market);
		Double line = event.odds().lineFor(market);
		if (odds == null) {
			return;
		}

		draftLegs.add(new DraftLeg(
				event.id(),
				event.league(),
				event.shortName(),
				market,
				event.selectionLabel(market),
				line != null ? line : 0.0,
				odds
		));
	}

	private boolean isLegSelected(String eventId, MarketType market) {
		for (DraftLeg leg : draftLegs) {
			if (leg.eventId().equals(eventId) && leg.market() == market) {
				return true;
			}
		}
		return false;
	}

	private void cycleCurrency(int delta) {
		WagerCurrency[] all = WagerCurrency.values();
		int idx = (selectedCurrency.ordinal() + delta + all.length) % all.length;
		selectedCurrency = all[idx];
		clampWagerAmount();
	}

	private void adjustWager(int delta) {
		int max = effectiveMaxWager();
		wagerAmount = Math.max(1, Math.min(max, wagerAmount + delta));
	}

	private void showLocalToast(String msg, boolean error) {
		this.toastMessage = msg;
		this.toastIsError = error;
		this.toastUntilMs = System.currentTimeMillis() + 4000L;
	}

	private boolean hasActiveToast() {
		return toastMessage != null && !toastMessage.isBlank() && System.currentTimeMillis() < toastUntilMs;
	}

	private void addClick(int x, int y, int w, int h, Runnable action) {
		clickAreas.add(new ClickArea(x, y, w, h, action));
	}

	private static boolean isHovered(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private static String shortNickname(String displayName) {
		if (displayName == null || displayName.isBlank()) {
			return "";
		}
		int lastSpace = displayName.lastIndexOf(' ');
		return lastSpace >= 0 ? displayName.substring(lastSpace + 1) : displayName;
	}

	private void playClick() {
		if (this.minecraft != null) {
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = clickAreas.size() - 1; i >= 0; i--) {
				ClickArea area = clickAreas.get(i);
				if (area.contains(event.x(), event.y())) {
					area.action().run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, isDoubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		int delta = (int) (-verticalAmount * 22);
		if (viewingMyBets) {
			myBetsScroll = Math.max(0, myBetsScroll + delta);
			return true;
		}
		if (mouseX >= leftX && mouseX < leftX + leftW && mouseY >= bodyY && mouseY < bodyY + bodyH) {
			gamesScroll = Math.max(0, gamesScroll + delta);
			return true;
		}
		if (mouseX >= rightX && mouseX < rightX + rightW && mouseY >= bodyY && mouseY < bodyY + bodyH) {
			slipScroll = Math.max(0, slipScroll + delta);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}
}
