package com.craftkings.item;

import com.craftkings.betting.BetSlipData;
import com.craftkings.betting.BettingService;
import com.craftkings.betting.OddsCalculator;
import com.craftkings.betting.SlipStatus;
import com.craftkings.registry.ModComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

public class BetSlipItem extends Item {
	public BetSlipItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
			BetSlipData data = stack.get(ModComponents.BET_SLIP_DATA);
			if (data == null) {
				serverPlayer.sendSystemMessage(Component.literal("[CraftKings] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
						.append(Component.literal("Blank Bet Slip. Place a bet at a CraftKings Terminal!").withStyle(ChatFormatting.GRAY)));
				return InteractionResult.SUCCESS;
			}
			BettingService.ActionResult result = serverPlayer.isShiftKeyDown()
					? BettingService.cancelSlip(serverPlayer, data.slipId(), stack)
					: BettingService.claimSlip(serverPlayer, data.slipId(), stack);
			if (!result.success()) {
				serverPlayer.getCooldowns().addCooldown(stack, 15);
			}
			return InteractionResult.SUCCESS.heldItemTransformedTo(serverPlayer.getItemInHand(hand));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		BetSlipData data = stack.get(ModComponents.BET_SLIP_DATA);
		return data != null && (data.status() == SlipStatus.WON || data.status() == SlipStatus.PUSH);
	}

	@Override
	public void appendHoverText(
			ItemStack stack,
			TooltipContext context,
			TooltipDisplay tooltipDisplay,
			Consumer<Component> tooltipAdder,
			TooltipFlag flag
	) {
		BetSlipData data = stack.get(ModComponents.BET_SLIP_DATA);
		if (data == null) {
			tooltipAdder.accept(Component.literal("Place parlays at a CraftKings Terminal").withStyle(ChatFormatting.GRAY));
			return;
		}

		ChatFormatting statusColor = switch (data.status()) {
			case PENDING -> ChatFormatting.YELLOW;
			case WON -> ChatFormatting.GREEN;
			case LOST -> ChatFormatting.RED;
			case PUSH -> ChatFormatting.AQUA;
			case CLAIMED, CANCELED -> ChatFormatting.GRAY;
		};

		tooltipAdder.accept(Component.literal("★ " + data.title() + " #" + data.shortCode() + " ★")
				.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		tooltipAdder.accept(Component.literal("Status: ")
				.withStyle(ChatFormatting.GRAY)
				.append(Component.literal(data.status().label()).withStyle(statusColor, ChatFormatting.BOLD)));
		tooltipAdder.accept(Component.literal("Wager: ")
				.withStyle(ChatFormatting.GRAY)
				.append(Component.literal(data.currency().formatAmount(data.wagerAmount())).withStyle(ChatFormatting.WHITE))
				.append(Component.literal(" (" + OddsCalculator.formatAmerican(data.combinedAmericanOdds()) + ")").withStyle(ChatFormatting.AQUA)));
		tooltipAdder.accept(Component.literal("Payout: ")
				.withStyle(ChatFormatting.GRAY)
				.append(Component.literal(data.currency().formatAmount(data.projectedPayout())).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)));

		if (!data.legSummaries().isEmpty()) {
			tooltipAdder.accept(Component.literal("── Legs ──").withStyle(ChatFormatting.DARK_GRAY));
			for (String leg : data.legSummaries()) {
				ChatFormatting legFmt = ChatFormatting.WHITE;
				if (leg.startsWith("[W]")) {
					legFmt = ChatFormatting.GREEN;
				} else if (leg.startsWith("[L]")) {
					legFmt = ChatFormatting.RED;
				} else if (leg.startsWith("[P]")) {
					legFmt = ChatFormatting.AQUA;
				}
				tooltipAdder.accept(Component.literal(leg).withStyle(legFmt));
			}
		}

		tooltipAdder.accept(Component.literal("Right-click to check live status or cash out")
				.withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.ITALIC));
		if (data.status() == SlipStatus.PENDING) {
			tooltipAdder.accept(Component.literal("Shift + Right-click to cancel & refund 1:1 before kickoff")
					.withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
		}
	}
}
