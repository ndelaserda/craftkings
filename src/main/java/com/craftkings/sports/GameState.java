package com.craftkings.sports;

public enum GameState {
	PRE,
	IN,
	POST,
	CANCELED;

	public static GameState fromEspn(String state, String statusName) {
		if (statusName != null) {
			String upper = statusName.toUpperCase();
			if (upper.contains("CANCEL") || upper.contains("POSTPON")) {
				return CANCELED;
			}
		}
		if (state == null) {
			return PRE;
		}
		return switch (state.toLowerCase()) {
			case "in" -> IN;
			case "post" -> POST;
			default -> PRE;
		};
	}
}
