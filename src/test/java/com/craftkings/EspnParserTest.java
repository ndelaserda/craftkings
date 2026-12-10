package com.craftkings;

import com.craftkings.sports.EspnParser;
import com.craftkings.sports.GameOdds;
import com.craftkings.sports.GameState;
import com.craftkings.sports.League;
import com.craftkings.sports.MarketType;
import com.craftkings.sports.SportsEvent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EspnParserTest {
	@Test
	void parsesModernDraftKingsOddsFromEspnScoreboard() {
		String json = """
				{
				  "events": [
				    {
				      "id": "401937107",
				      "date": "2026-12-11T00:00Z",
				      "competitions": [
				        {
				          "status": {
				            "type": { "name": "STATUS_SCHEDULED", "state": "pre", "shortDetail": "Thu 7:00 PM EST" }
				          },
				          "competitors": [
				            { "homeAway": "home", "score": "0", "team": { "abbreviation": "CHA", "displayName": "Charlotte Hornets" } },
				            { "homeAway": "away", "score": "0", "team": { "abbreviation": "NY", "displayName": "New York Knicks" } }
				          ],
				          "odds": [
				            {
				              "provider": { "name": "DraftKings" },
				              "details": "NY -4.5",
				              "overUnder": 207.5,
				              "spread": 4.5,
				              "moneyline": {
				                "home": { "close": { "odds": "+165" } },
				                "away": { "close": { "odds": "-197" } }
				              },
				              "pointSpread": {
				                "home": { "close": { "line": "+4.5", "odds": "-105" } },
				                "away": { "close": { "line": "-4.5", "odds": "-115" } }
				              },
				              "total": {
				                "over": { "close": { "line": "o207.5", "odds": "-109" } },
				                "under": { "close": { "line": "u207.5", "odds": "-111" } }
				              }
				            }
				          ]
				        }
				      ]
				    }
				  ]
				}
				""";

		List<SportsEvent> events = EspnParser.parseScoreboard(League.NBA, json);
		assertEquals(1, events.size());

		SportsEvent ev = events.get(0);
		assertEquals("401937107", ev.id());
		assertEquals("NY @ CHA", ev.shortName());
		assertEquals(GameState.PRE, ev.state());
		assertTrue(ev.isBettable());

		GameOdds odds = ev.odds();
		assertEquals("DraftKings", odds.provider());
		assertEquals(-197, odds.awayMoneyline());
		assertEquals(165, odds.homeMoneyline());
		assertEquals(-4.5, odds.awaySpread());
		assertEquals(-115, odds.awaySpreadOdds());
		assertEquals(4.5, odds.homeSpread());
		assertEquals(-105, odds.homeSpreadOdds());
		assertEquals(207.5, odds.overUnder());
		assertEquals(-109, odds.overOdds());
		assertEquals(-111, odds.underOdds());

		assertEquals("NY -4.5", ev.selectionLabel(MarketType.AWAY_SPREAD));
		assertEquals("CHA +4.5", ev.selectionLabel(MarketType.HOME_SPREAD));
		assertEquals("O 207.5", ev.selectionLabel(MarketType.OVER));
	}

	@Test
	void parsesLegacyOddsAndEvenPickemFallbacks() {
		String json = """
				{
				  "events": [
				    {
				      "id": "999",
				      "date": "2026-12-12T00:00Z",
				      "competitions": [
				        {
				          "status": {
				            "type": { "name": "STATUS_SCHEDULED", "state": "pre", "shortDetail": "Fri 8:00 PM" }
				          },
				          "competitors": [
				            { "homeAway": "home", "score": "0", "team": { "abbreviation": "KC", "displayName": "Kansas City Chiefs" } },
				            { "homeAway": "away", "score": "0", "team": { "abbreviation": "BUF", "displayName": "Buffalo Bills" } }
				          ],
				          "odds": [
				            {
				              "provider": { "name": "ESPN BET" },
				              "spread": -3.0,
				              "overUnder": 48.0,
				              "overOdds": -110,
				              "underOdds": -110,
				              "awayTeamOdds": { "moneyLine": "EVEN" },
				              "homeTeamOdds": { "moneyLine": -120 }
				            }
				          ]
				        }
				      ]
				    }
				  ]
				}
				""";

		List<SportsEvent> events = EspnParser.parseScoreboard(League.NFL, json);
		assertEquals(1, events.size());
		GameOdds odds = events.get(0).odds();
		assertEquals(100, odds.awayMoneyline());
		assertEquals(-120, odds.homeMoneyline());
		assertEquals(-3.0, odds.homeSpread());
		assertEquals(3.0, odds.awaySpread());
		assertEquals(48.0, odds.overUnder());
	}
}
