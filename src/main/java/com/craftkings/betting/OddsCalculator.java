package com.craftkings.betting;

import com.craftkings.sports.GameState;
import com.craftkings.sports.SportsEvent;

import java.util.List;

public final class OddsCalculator {
	public static final int MAX_PAYOUT = 100_000;
	public static final int MAX_PARLAY_LEGS = 10;

	private OddsCalculator() {
	}

	public static double americanToDecimal(int american) {
		if (american == 0) {
			return 1.0;
		}
		if (american > 0) {
			return 1.0 + (american / 100.0);
		}
		return 1.0 + (100.0 / Math.abs(american));
	}

	public static int decimalToAmerican(double decimal) {
		if (decimal <= 1.0001) {
			return -10000;
		}
		if (decimal >= 2.0) {
			return (int) Math.round((decimal - 1.0) * 100.0);
		}
		return -(int) Math.round(100.0 / (decimal - 1.0));
	}

	public static boolean meetsMinAmericanOdds(int actualAmerican, int minAmerican) {
		return americanToDecimal(actualAmerican) + 1e-6 >= americanToDecimal(minAmerican);
	}

	public static String formatAmerican(int american) {
		if (american == 100 || american == -100) {
			return "+100";
		}
		return american > 0 ? "+" + american : Integer.toString(american);
	}

	public static double parlayDecimalOdds(List<BetLeg> legs) {
		double product = 1.0;
		for (BetLeg leg : legs) {
			if (leg.status() == LegStatus.PUSH) {
				continue;
			}
			product *= americanToDecimal(leg.americanOdds());
		}
		return product;
	}

	public static int parlayAmericanOdds(List<BetLeg> legs) {
		long activeLegs = legs.stream().filter(l -> l.status() != LegStatus.PUSH).count();
		if (activeLegs == 0) {
			return 100;
		}
		if (activeLegs == 1) {
			for (BetLeg leg : legs) {
				if (leg.status() != LegStatus.PUSH) {
					return leg.americanOdds();
				}
			}
		}
		return decimalToAmerican(parlayDecimalOdds(legs));
	}

	public static int calculateProjectedPayout(int wagerAmount, List<BetLeg> legs) {
		return calculateProjectedPayout(wagerAmount, legs, MAX_PAYOUT);
	}

	/**
	 * Floors payouts (never rounds up in the player's favor) to eliminate
	 * 1-item heavy-favorite rounding exploits on multiplayer servers.
	 */
	public static int calculateProjectedPayout(int wagerAmount, List<BetLeg> legs, int maxPayoutCap) {
		if (wagerAmount <= 0 || legs.isEmpty()) {
			return 0;
		}
		boolean anyLost = legs.stream().anyMatch(l -> l.status() == LegStatus.LOST);
		if (anyLost) {
			return 0;
		}
		boolean allPush = legs.stream().allMatch(l -> l.status() == LegStatus.PUSH);
		if (allPush) {
			return wagerAmount;
		}
		double decimal = parlayDecimalOdds(legs);
		long computed = (long) Math.floor(wagerAmount * decimal + 1e-9);
		int cap = maxPayoutCap > 0 ? Math.min(maxPayoutCap, MAX_PAYOUT) : MAX_PAYOUT;
		return (int) Math.min(cap, Math.max(wagerAmount, computed));
	}

	public static boolean hasRealProfit(int wagerAmount, List<BetLeg> legs) {
		if (wagerAmount <= 0 || legs.isEmpty()) {
			return false;
		}
		double decimal = parlayDecimalOdds(legs);
		long computed = (long) Math.floor(wagerAmount * decimal + 1e-9);
		return computed > wagerAmount;
	}

	public static LegStatus evaluateLeg(BetLeg leg, SportsEvent event) {
		if (event == null) {
			return leg.status();
		}
		if (event.state() == GameState.CANCELED) {
			return LegStatus.PUSH;
		}
		if (event.state() != GameState.POST) {
			return LegStatus.PENDING;
		}

		int away = event.awayScore();
		int home = event.homeScore();
		return switch (leg.market()) {
			case AWAY_ML -> compareDouble(away, home);
			case HOME_ML -> compareDouble(home, away);
			case AWAY_SPREAD -> compareDouble(away + leg.line(), home);
			case HOME_SPREAD -> compareDouble(home + leg.line(), away);
			case OVER -> compareDouble(away + home, leg.line());
			case UNDER -> compareDouble(leg.line(), away + home);
		};
	}

	private static LegStatus compareDouble(double a, double b) {
		if (Math.abs(a - b) < 1e-6) {
			return LegStatus.PUSH;
		}
		return a > b ? LegStatus.WON : LegStatus.LOST;
	}
}
