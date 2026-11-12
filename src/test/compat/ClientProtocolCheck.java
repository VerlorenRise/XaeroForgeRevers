import drqad.fairXaero.XaeroRules;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xaero.lib.common.packet.PacketHandlerFull;
import xaero.lib.common.packet.payload.PacketPayload;
import xaero.lib.common.packet.payload.PacketPayloadCodec;
import xaero.lib.common.packet.type.PacketTypeManager;

/** Opt-in test against original client libraries, never packaged into the plugin. */
public class ClientProtocolCheck {
    private static final class Handler extends PacketHandlerFull {
        Handler(String channel) {
            super(Identifier.parse(channel), PacketTypeManager.Builder.begin().build(),
                    new CustomPacketPayload.Type<PacketPayload<?>>(Identifier.parse(channel)));
        }
        public <T> void sendToPlayer(ServerPlayer player, T packet) { throw new UnsupportedOperationException(); }
        public <T> void sendToServer(T packet) { throw new UnsupportedOperationException(); }
    }

    public static void main(String[] args) {
        Handler minimap = new Handler(XaeroRules.MINIMAP_CHANNEL);
        new xaero.hud.packet.MinimapPacketRegister().register(minimap);
        Handler worldmap = new Handler(XaeroRules.WORLDMAP_CHANNEL);
        new xaero.map.message.WorldMapMessageRegister().register(worldmap);
        PacketPayloadCodec mmCodec = new PacketPayloadCodec(minimap);
        PacketPayloadCodec wmCodec = new PacketPayloadCodec(worldmap);
        for (int mask = 0; mask < 16; mask++) {
            XaeroRules rules = new XaeroRules((mask & 1) != 0, (mask & 2) != 0,
                    (mask & 4) != 0, (mask & 8) != 0);
            FriendlyByteBuf mmBuffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(rules.minimapPayload()));
            FriendlyByteBuf wmBuffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(rules.worldMapPayload()));
            try {
                var mm = (xaero.hud.packet.basic.ClientboundRulesPacket) mmCodec.decode(mmBuffer).getPacket();
                var wm = (xaero.map.message.basic.ClientboundRulesPacket) wmCodec.decode(wmBuffer).getPacket();
                boolean caves = rules.allowCaveMode() && !rules.fairMode();
                check(mm.allowCaveModeOnServer == caves, "minimap caves");
                check(mm.allowNetherCaveModeOnServer == caves, "minimap nether caves");
                check(mm.allowRadarOnServer == (!rules.disableRadar() && !rules.fairMode()), "minimap radar");
                check(wm.allowCaveModeOnServer == caves, "worldmap caves");
                check(wm.allowNetherCaveModeOnServer == caves, "worldmap nether caves");
                check(mmBuffer.readableBytes() == 0 && wmBuffer.readableBytes() == 0, "trailing bytes");
            } finally {
                mmBuffer.release();
                wmBuffer.release();
            }
        }
        System.out.println("PASS: actual XaeroLib codec + Minimap/World Map packet registries decoded all 32 packets.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
