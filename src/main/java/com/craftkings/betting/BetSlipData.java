package com.craftkings.betting;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;
import java.util.UUID;

public record BetSlipData(
		UUID slipId,
		String shortCode,
		String title,
		WagerCurrency currency,
		int wagerAmount,
		int projectedPayout,
		int combinedAmericanOdds,
		SlipStatus status,
		List<String> legSummaries
) {
	public static final Codec<BetSlipData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BetSlip.UUID_STRING_CODEC.fieldOf("slipId").forGetter(BetSlipData::slipId),
			Codec.STRING.fieldOf("shortCode").forGetter(BetSlipData::shortCode),
			Codec.STRING.fieldOf("title").forGetter(BetSlipData::title),
			Codec.STRING.xmap(WagerCurrency::fromId, WagerCurrency::id).fieldOf("currency").forGetter(BetSlipData::currency),
			Codec.INT.fieldOf("wagerAmount").forGetter(BetSlipData::wagerAmount),
			Codec.INT.fieldOf("projectedPayout").forGetter(BetSlipData::projectedPayout),
			Codec.INT.fieldOf("combinedAmericanOdds").forGetter(BetSlipData::combinedAmericanOdds),
			Codec.STRING.xmap(SlipStatus::fromName, SlipStatus::name).optionalFieldOf("status", SlipStatus.PENDING).forGetter(BetSlipData::status),
			Codec.STRING.listOf().optionalFieldOf("legSummaries", List.of()).forGetter(BetSlipData::legSummaries)
	).apply(instance, BetSlipData::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, BetSlipData> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public BetSlipData decode(RegistryFriendlyByteBuf buf) {
			UUID slipId = UUID.fromString(buf.readUtf());
			String shortCode = buf.readUtf();
			String title = buf.readUtf();
			WagerCurrency currency = WagerCurrency.fromId(buf.readUtf());
			int wagerAmount = buf.readVarInt();
			int projectedPayout = buf.readVarInt();
			int combinedOdds = buf.readVarInt();
			SlipStatus status = SlipStatus.fromName(buf.readUtf());
			int legCount = buf.readVarInt();
			List<String> legs = new java.util.ArrayList<>(legCount);
			for (int i = 0; i < legCount; i++) {
				legs.add(buf.readUtf());
			}
			return new BetSlipData(slipId, shortCode, title, currency, wagerAmount, projectedPayout, combinedOdds, status, List.copyOf(legs));
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, BetSlipData value) {
			buf.writeUtf(value.slipId().toString());
			buf.writeUtf(value.shortCode());
			buf.writeUtf(value.title());
			buf.writeUtf(value.currency().id());
			buf.writeVarInt(value.wagerAmount());
			buf.writeVarInt(value.projectedPayout());
			buf.writeVarInt(value.combinedAmericanOdds());
			buf.writeUtf(value.status().name());
			buf.writeVarInt(value.legSummaries().size());
			for (String leg : value.legSummaries()) {
				buf.writeUtf(leg);
			}
		}
	};

	public static BetSlipData fromSlip(BetSlip slip) {
		List<String> summaries = slip.legs().stream()
				.map(leg -> {
					String icon = switch (leg.status()) {
						case PENDING -> "[*]";
						case WON -> "[W]";
						case LOST -> "[L]";
						case PUSH -> "[P]";
					};
					return icon + " " + leg.league().displayName() + " " + leg.selectionLabel()
							+ " (" + OddsCalculator.formatAmerican(leg.americanOdds()) + ") - " + leg.matchup();
				})
				.toList();
		return new BetSlipData(
				slip.slipId(),
				slip.shortCode(),
				slip.betTypeTitle(),
				slip.currency(),
				slip.wagerAmount(),
				slip.projectedPayout(),
				slip.combinedAmericanOdds(),
				slip.status(),
				summaries
		);
	}
}
