package com.craftkings.betting;

public enum LegStatus {
	PENDING("PENDING", 0xFFFACC15),
	WON("WON", 0xFF22C55E),
	LOST("LOST", 0xFFEF4444),
	PUSH("PUSH", 0xFF94A3B8);

	private final String label;
	private final int color;

	LegStatus(String label, int color) {
		this.label = label;
		this.color = color;
	}

	public String label() {
		return label;
	}

	public int color() {
		return color;
	}

	public static LegStatus fromName(String name) {
		for (LegStatus status : values()) {
			if (status.name().equalsIgnoreCase(name)) {
				return status;
			}
		}
		return PENDING;
	}
}
