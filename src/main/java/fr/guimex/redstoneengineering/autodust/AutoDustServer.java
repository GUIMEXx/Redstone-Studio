package fr.guimex.redstoneengineering.autodust;

import fr.guimex.redstoneengineering.autodust.AutoDustProtocol.Request;
import fr.guimex.redstoneengineering.autodust.AutoDustProtocol.Status;
import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/** Le serveur intégré ne possède qu'un propriétaire. Tout l'état reste sur son fil. */
@NullMarked
public final class AutoDustServer {
    private static @Nullable Session session;

    private AutoDustServer() {}

    public static void register() {
        AutoDustProtocol.register();
        ServerPlayConnectionEvents.JOIN.register((connection, _, server) -> {
            if (!server.isDedicatedServer() && server.isSingleplayerOwner(connection.player.nameAndId())) {
                session = new Session(connection);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((connection, _) -> {
            Session current = session;
            if (current != null && current.connection == connection) {
                session = null;
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(_ -> session = null);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (request, context) -> {
            Session current = session;
            if (current != null && current.connection.player == context.player()) {
                current.receive(Objects.requireNonNull(request));
            }
        });
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, _, _) -> revoke(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((before, _, _) -> revoke(before));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Session current = session;
            var activation = current == null ? null : current.activation;
            if (current != null && activation != null && !activation.valid(server)) {
                current.activation = null;
                current.reply();
            }
        });
    }

    private static void revoke(ServerPlayer player) {
        Session current = session;
        Activation active = current == null ? null : current.activation;
        if (current != null && active != null && active.player == player) {
            current.activation = null;
            current.reply();
        }
    }

    /** Point d'entrée du Mixin après la pose réussie du support. */
    public static void onPlaced(ServerLevel level, ServerPlayer player, BlockPos source, Block support,
                                InteractionHand hand) {
        Session current = session;
        Activation active = current == null ? null : current.activation;
        if (current == null || active == null || active.player != player || active.level != level) {
            return;
        }
        AutoDustPlacement.tryDust(level, player, source, support, hand, active.filter,
                () -> session == current && current.activation == active && active.valid(level.getServer()));
    }

    record Activation(ServerPlayer player, ServerLevel level, AutoDustFilter filter,long placementRevision) {
        boolean valid(MinecraftServer server) {
            return placementRevision==Permissions.placementRevision() && Permissions.allowed(Permissions.Right.PLACE)
                    && player.level() == level && server == level.getServer() && !server.isDedicatedServer()
                    && server.isSingleplayer() && !server.isPublished() && server.getPlayerCount() == 1
                    && server.getPlayerList().getPlayer(player.getUUID()) == player
                    && server.isSingleplayerOwner(player.nameAndId()) && player.connection.isAcceptingMessages()
                    && player.isAlive() && !player.isRemoved() && player.isCreative() && player.mayBuild();
        }
    }

    private static final class Session {
        private final ServerGamePacketListenerImpl connection;
        private long sequence;
        private @Nullable Activation activation;

        Session(ServerGamePacketListenerImpl connection) {
            this.connection = connection;
        }

        void receive(Request request) {
            if (request.sequence() <= sequence) {
                return;
            }
            sequence = request.sequence();
            activation = null;
            ServerPlayer player = connection.player;
            ServerLevel level = player.level();
            if (request.enable() && request.dimension().equals(level.dimension().identifier())
                    && FilterMask.valid(request.mask()) && ServerPlayNetworking.canSend(player, Status.TYPE)) {
                var next = new Activation(player, level, FilterMask.decode(request.mask()), Permissions.placementRevision());
                if (next.filter.hasSupports() && next.valid(level.getServer())) {
                    activation = next;
                }
            }
            reply();
        }

        void reply() {
            if (connection.isAcceptingMessages() && ServerPlayNetworking.canSend(connection, Status.TYPE)) {
                ServerPlayNetworking.send(connection.player, new Status(sequence, activation != null));
            }
        }
    }
}
