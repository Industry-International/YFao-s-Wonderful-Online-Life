package org.yfao.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.yfao.network.CrossingNotice;
import org.yfao.worldgen.CocoonBridges;
import org.yfao.worldgen.CocoonBridges.Row;

/** 一次通行只投一次，客户端再与聊天栏共用冷却。桥外只追踪从桥边入水的短距离横渡。 */
final class CocoonCrossing {
    private Row bridge;
    private BlockPos previous;
    private BlockPos lastBridge;
    private int direction;
    private int start;
    private int furthest;
    private int still;
    private int away;
    private boolean swimming;
    private boolean delivered;
    private boolean onDeck;

    void sample(ServerPlayer player, Row row) {
        BlockPos pos = player.blockPosition();
        if (previous != null && !pos.closerThan(previous, 8)) bridge = null;
        boolean stopped = pos.equals(previous);
        previous = pos;
        if (player.isPassenger() || player.getAbilities().flying || player.isFallFlying()) {
            bridge = null;
            return;
        }
        if (row != null) {
            if (bridge == null || !bridge.north().equals(row.north())) {
                begin(row, pos);
                if (player.getRandom().nextInt(8) == 0) send(player, CrossingNotice.ENTER);
            }
            onDeck = true;
            away = 0;
            int distance = (pos.getZ() - start) * direction;
            still = stopped ? still + 5 : 0;
            furthest = Math.max(furthest, distance);
            if (still >= 100) send(player, CrossingNotice.WAIT);
            else if (furthest - distance >= 4) send(player, CrossingNotice.BACK);
            else if (distance >= row.length() / 2 && distance - 2 < row.length() / 2 && !stopped
                    && player.getRandom().nextInt(12) == 0) send(player, CrossingNotice.MIDDLE);
            return;
        }
        if (bridge == null) {
            if (player.isInWater()) {
                Row nearby = CocoonBridges.nearDeck(player.serverLevel(), pos);
                if (nearby != null) {
                    begin(nearby, pos);
                    onDeck = false;
                    swimming = true;
                }
            }
            return;
        }
        if (player.isInWater()) {
            if (onDeck) send(player, CrossingNotice.SPLASH);
            swimming = true;
        }
        int remaining = direction * ((direction > 0 ? bridge.south() : bridge.north()).getZ() - pos.getZ());
        if (remaining <= 1 && (pos.getZ() - start) * direction >= bridge.length() / 2 && !player.isInWater()) {
            if (swimming) send(player, CrossingNotice.BYPASS);
            else if (player.getRandom().nextInt(10) == 0) send(player, CrossingNotice.MIGRATE);
            else send(player, CrossingNotice.ACROSS);
            bridge = null;
        } else if ((away += 5) >= (swimming ? 380 : 25)) {
            bridge = null;
        }
    }

    private void begin(Row row, BlockPos pos) {
        bridge = row;
        start = pos.getZ();
        direction = start - row.north().getZ() < row.length() / 2 ? 1 : -1;
        away = furthest = still = 0;
        delivered = swimming = false;
    }

    private void send(ServerPlayer player, CrossingNotice notice) {
        if (delivered) return;
        delivered = true;
        boolean again = bridge.north().equals(lastBridge);
        lastBridge = bridge.north();
        if (player.connection.hasChannel(CrossingNotice.TYPE) && player.getRandom().nextInt(4) != 0) {
            PacketDistributor.sendToPlayer(player, again && notice == CrossingNotice.ACROSS ? CrossingNotice.AGAIN : notice);
        }
    }
}
