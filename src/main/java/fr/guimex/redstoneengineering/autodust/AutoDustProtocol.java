package fr.guimex.redstoneengineering.autodust;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NullMarked;

/** Une demande par changement d'état, jamais de coordonnées ni de message par bloc. */
@NullMarked
public final class AutoDustProtocol {
    private AutoDustProtocol() {}

    public record Request(long sequence, Identifier dimension, boolean enable, int mask) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("redstoneengineering", "autodust_v1"));

        public Request(long sequence, Identifier dimension, boolean enable, AutoDustFilter filter) {
            this(sequence, dimension, enable, enable ? FilterMask.encode(filter) : 0);
        }

        @Override public Type<Request> type() { return TYPE; }
    }

    public record Status(long sequence, boolean active) implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(Identifier.fromNamespaceAndPath("redstoneengineering", "autodust_status_v1"));

        @Override public Type<Status> type() { return TYPE; }
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, CustomPacketPayload.codec((request, buf) -> {
            buf.writeLong(request.sequence());
            buf.writeIdentifier(request.dimension());
            buf.writeBoolean(request.enable());
            buf.writeInt(request.mask());
        }, buf -> new Request(buf.readLong(), buf.readIdentifier(), buf.readBoolean(), buf.readInt())));
        PayloadTypeRegistry.clientboundPlay().register(Status.TYPE, CustomPacketPayload.codec((status, buf) -> {
            buf.writeLong(status.sequence());
            buf.writeBoolean(status.active());
        }, buf -> new Status(buf.readLong(), buf.readBoolean())));
    }
}
