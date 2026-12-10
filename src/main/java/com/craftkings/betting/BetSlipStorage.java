package com.craftkings.betting;

import com.craftkings.CraftKingsMod;
import com.craftkings.sports.SportsEvent;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class BetSlipStorage extends SavedData {
	public static final Codec<BetSlipStorage> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BetSlip.CODEC.listOf().optionalFieldOf("slips", List.of()).forGetter(BetSlipStorage::getAllSlipsList)
	).apply(instance, BetSlipStorage::new));

	public static final SavedDataType<BetSlipStorage> TYPE = new SavedDataType<>(
			CraftKingsMod.id("bet_slips"),
			BetSlipStorage::new,
			CODEC,
			DataFixTypes.SAVED_DATA_COMMAND_STORAGE
	);

	private final Map<UUID, BetSlip> slips = new LinkedHashMap<>();

	public BetSlipStorage() {
	}

	public BetSlipStorage(List<BetSlip> initialSlips) {
		for (BetSlip slip : initialSlips) {
			slips.put(slip.slipId(), slip);
		}
	}

	public static BetSlipStorage get(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		return overworld.getDataStorage().computeIfAbsent(TYPE);
	}

	public List<BetSlip> getAllSlipsList() {
		return new ArrayList<>(slips.values());
	}

	public void addSlip(BetSlip slip) {
		slips.put(slip.slipId(), slip);
		setDirty();
	}

	public Optional<BetSlip> getSlip(UUID slipId) {
		return Optional.ofNullable(slips.get(slipId));
	}

	public void updateSlip(BetSlip slip) {
		slips.put(slip.slipId(), slip);
		setDirty();
	}

	public List<BetSlip> getSlipsForPlayer(UUID playerUuid) {
		return slips.values().stream()
				.filter(s -> s.playerUuid().equals(playerUuid))
				.sorted(Comparator.comparingLong(BetSlip::placedAtEpochSec).reversed())
				.toList();
	}

	public List<BetSlip> getPendingSlips() {
		return slips.values().stream()
				.filter(s -> s.status() == SlipStatus.PENDING)
				.toList();
	}

	/**
	 * Evaluates all pending slips against latest events.
	 * Returns slips whose overall status newly settled (PENDING -> WON / LOST / PUSH).
	 */
	public List<BetSlip> evaluateAllPending(Map<String, SportsEvent> events) {
		List<BetSlip> newlySettled = new ArrayList<>();
		boolean anyChanged = false;

		for (UUID id : new ArrayList<>(slips.keySet())) {
			BetSlip current = slips.get(id);
			if (current == null || current.status() == SlipStatus.CLAIMED) {
				continue;
			}
			BetSlip updated = current.evaluate(events);
			if (updated != current) {
				slips.put(id, updated);
				anyChanged = true;
				if (current.status() == SlipStatus.PENDING && updated.status() != SlipStatus.PENDING) {
					newlySettled.add(updated);
				}
			}
		}

		if (anyChanged) {
			setDirty();
		}
		return newlySettled;
	}
}
