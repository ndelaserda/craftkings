package com.craftkings.block;

import com.craftkings.CraftKingsMod;
import com.craftkings.betting.BettingService;
import com.craftkings.network.CraftKingsNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

public class SportsbookTerminalBlock extends HorizontalDirectionalBlock {
	public SportsbookTerminalBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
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
}
