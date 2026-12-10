package com.craftkings.betting;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Supplier;

public enum WagerCurrency {
	COPPER("copper", "Copper Ingot", "Copper Ingots", () -> Items.COPPER_INGOT, () -> Items.COPPER_BLOCK.weathering().unaffected(), 0xFFE07B39),
	IRON("iron", "Iron Ingot", "Iron Ingots", () -> Items.IRON_INGOT, () -> Items.IRON_BLOCK, 0xFFDCDCDC),
	GOLD("gold", "Gold Ingot", "Gold Ingots", () -> Items.GOLD_INGOT, () -> Items.GOLD_BLOCK, 0xFFFFD54F),
	EMERALD("emerald", "Emerald", "Emeralds", () -> Items.EMERALD, () -> Items.EMERALD_BLOCK, 0xFF22C55E),
	DIAMOND("diamond", "Diamond", "Diamonds", () -> Items.DIAMOND, () -> Items.DIAMOND_BLOCK, 0xFF38BDF8),
	NETHERITE("netherite", "Netherite Ingot", "Netherite Ingots", () -> Items.NETHERITE_INGOT, () -> Items.NETHERITE_BLOCK, 0xFFA78BFA);

	private final String id;
	private final String singularName;
	private final String pluralName;
	private final Supplier<Item> baseItem;
	private final Supplier<Item> blockItem;
	private final int color;

	WagerCurrency(String id, String singularName, String pluralName, Supplier<Item> baseItem, Supplier<Item> blockItem, int color) {
		this.id = id;
		this.singularName = singularName;
		this.pluralName = pluralName;
		this.baseItem = baseItem;
		this.blockItem = blockItem;
		this.color = color;
	}

	public String id() {
		return id;
	}

	public String singularName() {
		return singularName;
	}

	public String pluralName() {
		return pluralName;
	}

	public String formatAmount(int amount) {
		return amount + " " + (amount == 1 ? singularName : pluralName);
	}

	public Item baseItem() {
		return baseItem.get();
	}

	public Item blockItem() {
		return blockItem.get();
	}

	public int color() {
		return color;
	}

	public int countInInventory(Inventory inv) {
		int total = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.is(baseItem())) {
				total += stack.getCount();
			} else if (stack.is(blockItem())) {
				total += stack.getCount() * 9;
			}
		}
		return total;
	}

	public boolean consumeFromInventory(ServerPlayer player, int amount) {
		if (amount <= 0) {
			return false;
		}
		Inventory inv = player.getInventory();
		if (countInInventory(inv) < amount) {
			return false;
		}

		int remaining = amount;
		// First consume loose ingots/gems
		Item base = baseItem();
		Item block = blockItem();
		for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.is(base)) {
				int take = Math.min(remaining, stack.getCount());
				stack.shrink(take);
				remaining -= take;
			}
		}

		// Then consume blocks (9 units each), refunding any change
		int change = 0;
		for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.is(block)) {
				int blocksNeeded = (remaining + 8) / 9;
				int takeBlocks = Math.min(blocksNeeded, stack.getCount());
				stack.shrink(takeBlocks);
				int valueTaken = takeBlocks * 9;
				if (valueTaken >= remaining) {
					change += (valueTaken - remaining);
					remaining = 0;
				} else {
					remaining -= valueTaken;
				}
			}
		}

		if (change > 0) {
			giveStacks(player, base, change);
		}
		inv.setChanged();
		player.inventoryMenu.broadcastChanges();
		player.containerMenu.broadcastChanges();
		return true;
	}

	public String formatPayoutBreakdown(int amount) {
		if (amount >= 18) {
			int blocks = amount / 9;
			int remainder = amount % 9;
			String base = formatAmount(amount);
			if (remainder > 0) {
				return base + " (" + blocks + " " + (blocks == 1 ? "Block" : "Blocks") + " + " + remainder + ")";
			}
			return base + " (" + blocks + " " + (blocks == 1 ? "Block" : "Blocks") + ")";
		}
		return formatAmount(amount);
	}

	public void givePayout(ServerPlayer player, int amount) {
		if (amount <= 0) {
			return;
		}
		if (amount >= 18) {
			int blocks = amount / 9;
			int remainder = amount % 9;
			giveStacks(player, blockItem(), blocks);
			if (remainder > 0) {
				giveStacks(player, baseItem(), remainder);
			}
		} else {
			giveStacks(player, baseItem(), amount);
		}
		player.getInventory().setChanged();
		player.inventoryMenu.broadcastChanges();
		player.containerMenu.broadcastChanges();
	}

	private static void giveStacks(ServerPlayer player, Item item, int totalCount) {
		int remaining = totalCount;
		int maxStack = item.getDefaultMaxStackSize();
		while (remaining > 0) {
			int batch = Math.min(remaining, maxStack);
			ItemStack stack = new ItemStack(item, batch);
			boolean added = player.getInventory().add(stack);
			if (!added || !stack.isEmpty()) {
				player.spawnAtLocation(player.level(), stack);
			}
			remaining -= batch;
		}
	}

	public static WagerCurrency fromId(String id) {
		if (id == null) {
			return DIAMOND;
		}
		for (WagerCurrency currency : values()) {
			if (currency.id.equalsIgnoreCase(id) || currency.name().equalsIgnoreCase(id)) {
				return currency;
			}
		}
		return DIAMOND;
	}
}
