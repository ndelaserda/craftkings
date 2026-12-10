package com.craftkings.item;

import com.craftkings.CraftKingsMod;
import com.craftkings.betting.BettingService;
import com.craftkings.network.CraftKingsNetworking;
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

public class CraftKingsPhoneItem extends Item {
	public CraftKingsPhoneItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
			CraftKingsNetworking.openSportsbookFor(serverPlayer);
			if (CraftKingsMod.getSportsService().isStale()) {
				var server = serverPlayer.level().getServer();
				CraftKingsMod.getSportsService().refreshAllAsync(false).thenRun(() -> {
					if (server != null) {
						server.execute(() -> {
							BettingService.evaluatePendingAndNotify(server);
							if (!serverPlayer.hasDisconnected()) {
								CraftKingsNetworking.sendSync(serverPlayer, false, "", false);
							}
						});
					}
				});
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(
			ItemStack stack,
			TooltipContext context,
			TooltipDisplay tooltipDisplay,
			Consumer<Component> tooltipAdder,
			TooltipFlag flag
	) {
		tooltipAdder.accept(Component.literal("★ CraftKings Mobile Sportsbook ★")
				.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		tooltipAdder.accept(Component.literal("Right-click to browse live NFL, NBA, MLB & NHL odds")
				.withStyle(ChatFormatting.GRAY));
		tooltipAdder.accept(Component.literal("and build parlays from anywhere!")
				.withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.ITALIC));
	}
}
