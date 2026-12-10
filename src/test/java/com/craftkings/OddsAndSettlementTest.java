package com.craftkings;

import com.craftkings.betting.BetLeg;
import com.craftkings.betting.BetSlip;
import com.craftkings.betting.LegStatus;
import com.craftkings.betting.OddsCalculator;
import com.craftkings.betting.SlipStatus;
import com.craftkings.betting.WagerCurrency;
import com.craftkings.config.CraftKingsConfig;
import com.craftkings.sports.GameOdds;
import com.craftkings.sports.GameState;
import com.craftkings.sports.League;
import com.craftkings.sports.MarketType;
import com.craftkings.sports.SportsEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class OddsAndSettlementTest {
	@Test
	void calculatesAmericanDecimalAndFlooredParlayPayoutsAccurately() {
		assertEquals(2.5, OddsCalculator.americanToDecimal(150), 1e-6);
		assertEquals(1.5, OddsCalculator.americanToDecimal(-200), 1e-6);
		assertEquals(150, OddsCalculator.decimalToAmerican(2.5));
		assertEquals(-200, OddsCalculator.decimalToAmerican(1.5));

		BetLeg leg1 = new BetLeg("g1", League.NBA, "NY @ CHA", MarketType.AWAY_ML, "NY ML", 0.0, 150, LegStatus.PENDING, "");
		BetLeg leg2 = new BetLeg("g2", League.NFL, "KC @ BUF", MarketType.OVER, "O 48.5", 48.5, -110, LegStatus.PENDING, "");

		// 2.5 * (1 + 100/110) = 4.7727x -> floored: 10 Diamonds -> 47 Diamonds
		assertEquals(4.772727, OddsCalculator.parlayDecimalOdds(List.of(leg1, leg2)), 1e-4);
		assertEquals(377, OddsCalculator.parlayAmericanOdds(List.of(leg1, leg2)));
		assertEquals(47, OddsCalculator.calculateProjectedPayout(10, List.of(leg1, leg2)));

		// Max payout cap is enforced cleanly
		assertEquals(30, OddsCalculator.calculateProjectedPayout(10, List.of(leg1, leg2), 30));
	}

	@Test
	void preventsOneItemHeavyFavoriteRoundingExploit() {
		BetLeg heavyFavorite = new BetLeg("g1", League.NBA, "BOS @ DET", MarketType.HOME_ML, "BOS ML", 0.0, -800, LegStatus.PENDING, "");

		// Betting 1 Netherite on -800 (1.125x) yields 0 whole-unit profit -> blocked!
		assertFalse(OddsCalculator.hasRealProfit(1, List.of(heavyFavorite)));
		// Betting 8 Netherite on -800 (1.125x) yields 9 Netherite (+1 real profit) -> allowed
		assertTrue(OddsCalculator.hasRealProfit(8, List.of(heavyFavorite)));
		assertEquals(9, OddsCalculator.calculateProjectedPayout(8, List.of(heavyFavorite)));
	}

	@Test
	void enforcesMinimumAmericanOddsViaDecimalComparison() {
		assertTrue(OddsCalculator.meetsMinAmericanOdds(-150, -200));
		assertTrue(OddsCalculator.meetsMinAmericanOdds(+100, -200));
		assertFalse(OddsCalculator.meetsMinAmericanOdds(-250, -200));

		assertFalse(OddsCalculator.meetsMinAmericanOdds(-110, +100));
		assertTrue(OddsCalculator.meetsMinAmericanOdds(+100, +100));
		assertTrue(OddsCalculator.meetsMinAmericanOdds(+250, +100));

		assertFalse(OddsCalculator.meetsMinAmericanOdds(+950, +1000));
		assertTrue(OddsCalculator.meetsMinAmericanOdds(+1000, +1000));
		assertTrue(OddsCalculator.meetsMinAmericanOdds(+1230, +1000));
	}

	@Test
	void configJsonRoundTripsCurrencyRules() {
		CraftKingsConfig def = CraftKingsConfig.defaults();
		assertEquals(1000, def.ruleFor(WagerCurrency.NETHERITE).minAmericanOdds());
		assertEquals(4, def.ruleFor(WagerCurrency.NETHERITE).maxWager());
		assertEquals(-125, def.ruleFor(WagerCurrency.DIAMOND).minAmericanOdds());
		assertEquals(32, def.ruleFor(WagerCurrency.DIAMOND).maxWager());
		assertEquals(256, def.ruleFor(WagerCurrency.DIAMOND).maxPayout());
		assertNull(def.ruleFor(WagerCurrency.IRON).minAmericanOdds());

		CraftKingsConfig parsed = CraftKingsConfig.parseJson(def.toJson());
		assertEquals(def.maxParlayLegs(), parsed.maxParlayLegs());
		for (WagerCurrency currency : WagerCurrency.values()) {
			assertEquals(def.ruleFor(currency), parsed.ruleFor(currency));
		}
	}

	@Test
	void evaluatesParlayWinLossAndPushLegReduction() {
		SportsEvent game1 = new SportsEvent("g1", League.NBA, "LAL @ BOS", "LAL", "Lakers", 118, "BOS", "Celtics", 109, "", "Final", GameState.POST, GameOdds.EMPTY);
		SportsEvent game2 = new SportsEvent("g2", League.NFL, "KC @ BUF", "KC", "Chiefs", 24, "BUF", "Bills", 21, "", "Final", GameState.POST, GameOdds.EMPTY);

		BetLeg winLeg = new BetLeg("g1", League.NBA, "LAL @ BOS", MarketType.AWAY_ML, "LAL ML", 0.0, +150, LegStatus.PENDING, "");
		BetLeg pushSpreadLeg = new BetLeg("g2", League.NFL, "KC @ BUF", MarketType.AWAY_SPREAD, "KC -3", -3.0, -110, LegStatus.PENDING, "");

		BetSlip slip = new BetSlip(
				UUID.randomUUID(),
				UUID.randomUUID(),
				"Steve",
				1000L,
				WagerCurrency.DIAMOND,
				10,
				List.of(winLeg, pushSpreadLeg),
				SlipStatus.PENDING,
				0
		);

		BetSlip settled = slip.evaluate(Map.of("g1", game1, "g2", game2));
		assertEquals(SlipStatus.WON, settled.status());
		assertEquals(LegStatus.WON, settled.legs().get(0).status());
		assertEquals(LegStatus.PUSH, settled.legs().get(1).status());
		// Since leg 2 pushed, payout reduces to leg 1 (+150 = 2.5x): 10 * 2.5 = 25 Diamonds
		assertEquals(25, settled.settledPayoutAmount());
	}

	@Test
	void evaluatesAllPushRefundAndSingleLoss() {
		SportsEvent canceled = new SportsEvent("g3", League.NHL, "NYR @ BOS", "NYR", "Rangers", 0, "BOS", "Bruins", 0, "", "Canceled", GameState.CANCELED, GameOdds.EMPTY);
		BetLeg leg = new BetLeg("g3", League.NHL, "NYR @ BOS", MarketType.HOME_ML, "BOS ML", 0.0, -120, LegStatus.PENDING, "");

		BetSlip slip = new BetSlip(
				UUID.randomUUID(),
				UUID.randomUUID(),
				"Alex",
				1000L,
				WagerCurrency.EMERALD,
				12,
				List.of(leg),
				SlipStatus.PENDING,
				0
		);

		BetSlip settled = slip.evaluate(Map.of("g3", canceled));
		assertEquals(SlipStatus.PUSH, settled.status());
		assertEquals(12, settled.settledPayoutAmount());
	}

	@Test
	void allowsCancelOnlyWhenAllGamesAreUpcomingAndBeforeKickoff() {
		SportsEvent futureGame = new SportsEvent("g1", League.NBA, "LAL @ BOS", "LAL", "Lakers", 0, "BOS", "Celtics", 0, "2099-01-01T00:00Z", "Upcoming", GameState.PRE, GameOdds.EMPTY);
		SportsEvent liveGame = new SportsEvent("g2", League.NFL, "KC @ BUF", "KC", "Chiefs", 7, "BUF", "Bills", 3, "2020-01-01T00:00Z", "Q1", GameState.IN, GameOdds.EMPTY);
		SportsEvent pastTipoffPre = new SportsEvent("g3", League.NBA, "NY @ MIA", "NY", "Knicks", 0, "MIA", "Heat", 0, "2020-01-01T00:00Z", "Starting", GameState.PRE, GameOdds.EMPTY);

		BetLeg legFuture = new BetLeg("g1", League.NBA, "LAL @ BOS", MarketType.AWAY_ML, "LAL ML", 0.0, +150, LegStatus.PENDING, "");
		BetLeg legLive = new BetLeg("g2", League.NFL, "KC @ BUF", MarketType.HOME_ML, "BUF ML", 0.0, -110, LegStatus.PENDING, "");
		BetLeg legPastTip = new BetLeg("g3", League.NBA, "NY @ MIA", MarketType.AWAY_ML, "NY ML", 0.0, +110, LegStatus.PENDING, "");

		BetSlip cancelable = new BetSlip(UUID.randomUUID(), UUID.randomUUID(), "Steve", 1000L, WagerCurrency.DIAMOND, 5, List.of(legFuture), SlipStatus.PENDING, 0);
		BetSlip startedParlay = new BetSlip(UUID.randomUUID(), UUID.randomUUID(), "Steve", 1000L, WagerCurrency.DIAMOND, 5, List.of(legFuture, legLive), SlipStatus.PENDING, 0);
		BetSlip pastKickoff = new BetSlip(UUID.randomUUID(), UUID.randomUUID(), "Steve", 1000L, WagerCurrency.DIAMOND, 5, List.of(legPastTip), SlipStatus.PENDING, 0);

		Map<String, SportsEvent> events = Map.of("g1", futureGame, "g2", liveGame, "g3", pastTipoffPre);
		assertTrue(cancelable.canCancel(events));
		assertFalse(startedParlay.canCancel(events));
		assertFalse(pastKickoff.canCancel(events));
		assertFalse(cancelable.markCanceled().canCancel(events));
	}
}
