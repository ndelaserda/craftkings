package com.craftkings.betting;

public enum SlipStatus {
	PENDING("LIVE / PENDING", 0xFFFACC15),
	WON("WINNER!", 0xFF22C55E),
	LOST("LOST", 0xFFEF4444),
	PUSH("PUSH (REFUND)", 0xFF38BDF8),
	CLAIMED("PAID OUT", 0xFF94A3B8),
	CANCELED("CANCELED", 0xFF94A3B8);

	private final String label;
	private final int color;

	SlipStatus(String label, int color) {
		this.label = label;
		this.color = color;
	}

	public String label() {
		return label;
	}

	public int color() {
		return color;
	}

	public boolean isClaimable() {
		return this == WON || this == PUSH;
	}

	public static SlipStatus fromName(String name) {
		for (SlipStatus status : values()) {
			if (status.name().equalsIgnoreCase(name)) {
				return status;
			}
		}
		return PENDING;
	}
}
