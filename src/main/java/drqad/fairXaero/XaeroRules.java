package drqad.fairXaero;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** Policy and wire format for Xaero's legacy native rules packet (index 4). */
public record XaeroRules(boolean disableMinimap, boolean fairMode,
                         boolean disableRadar, boolean allowCaveMode) {
    public static final String MINIMAP_CHANNEL = "xaerominimap:main";
    public static final String WORLDMAP_CHANNEL = "xaeroworldmap:main";

    public XaeroRules withBypasses(boolean disableBypass, boolean fairBypass, boolean radarBypass) {
        return new XaeroRules(disableMinimap && !disableBypass, fairMode && !fairBypass,
                disableRadar && !radarBypass, allowCaveMode);
    }

    public byte[] minimapPayload() {
        return payload(true);
    }

    public byte[] worldMapPayload() {
        return payload(false);
    }

    private byte[] payload(boolean minimap) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(4); // Xaero packet discriminator, not a VarInt or channel name.
            out.writeByte(10); // Network NBT: unnamed TAG_Compound, no root-name bytes.
            boolean cavesAllowed = allowCaveMode && !fairMode;
            writeBoolean(out, "cm", cavesAllowed);
            writeBoolean(out, "ncm", cavesAllowed);
            if (minimap) {
                writeBoolean(out, "r", !disableRadar && !fairMode);
            }
            out.writeByte(0); // TAG_End
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new AssertionError("In-memory packet encoding failed", impossible);
        }
    }

    private static void writeBoolean(DataOutputStream out, String name, boolean value) throws IOException {
        out.writeByte(1); // TAG_Byte
        out.writeUTF(name);
        out.writeBoolean(value);
    }
}
