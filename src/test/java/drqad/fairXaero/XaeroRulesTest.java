package drqad.fairXaero;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Also runnable directly by build.ps1 when Maven isn't on PATH. */
public class XaeroRulesTest {
    public static void main(String[] args) throws Exception {
        XaeroRulesTest test = new XaeroRulesTest();
        test.packetMatrix();
        test.bypassMatrix();
        test.defaultPolicyAndFreshBuffers();
        System.out.println("XaeroRules: 16 policy combinations, 128 bypass combinations, NBT and buffer checks passed.");
    }

    @Test
    void packetMatrix() throws Exception {
        for (int mask = 0; mask < 16; mask++) {
            boolean disable = (mask & 1) != 0;
            boolean fair = (mask & 2) != 0;
            boolean radar = (mask & 4) != 0;
            boolean caves = (mask & 8) != 0;
            XaeroRules rules = new XaeroRules(disable, fair, radar, caves);
            Map<String, Boolean> mm = decode(rules.minimapPayload());
            check(mm.equals(Map.of("cm", caves && !fair, "ncm", caves && !fair,
                    "r", !radar && !fair)), "Wrong minimap policy: " + rules);
            check(decode(rules.worldMapPayload()).equals(Map.of("cm", caves && !fair,
                    "ncm", caves && !fair)), "Wrong world map policy: " + rules);
        }
    }

    @Test
    void bypassMatrix() {
        for (int mask = 0; mask < 16; mask++) {
            XaeroRules rules = new XaeroRules((mask & 1) != 0, (mask & 2) != 0,
                    (mask & 4) != 0, (mask & 8) != 0);
            for (int bypass = 0; bypass < 8; bypass++) {
                XaeroRules result = rules.withBypasses((bypass & 1) != 0,
                        (bypass & 2) != 0, (bypass & 4) != 0);
                check(result.disableMinimap() == (rules.disableMinimap() && (bypass & 1) == 0), "disable bypass");
                check(result.fairMode() == (rules.fairMode() && (bypass & 2) == 0), "fair bypass");
                check(result.disableRadar() == (rules.disableRadar() && (bypass & 4) == 0), "radar bypass");
                check(result.allowCaveMode() == rules.allowCaveMode(), "cave permission changed");
            }
        }
    }

    @Test
    void defaultPolicyAndFreshBuffers() throws Exception {
        XaeroRules rules = new XaeroRules(false, false, true, true);
        check(decode(rules.minimapPayload()).equals(Map.of("cm", true, "ncm", true, "r", false)), "default policy");
        byte[] altered = rules.minimapPayload();
        altered[0] = 99;
        check(rules.minimapPayload()[0] == 4, "payload buffer leaked");
        check(rules.worldMapPayload().length == 16, "world map packet size");
        check(rules.minimapPayload().length == 21, "minimap packet size");
    }

    private static Map<String, Boolean> decode(byte[] payload) throws Exception {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        check(in.readUnsignedByte() == 4, "packet index");
        check(in.readUnsignedByte() == 10, "unnamed NBT root");
        Map<String, Boolean> result = new LinkedHashMap<>();
        for (int tag; (tag = in.readUnsignedByte()) != 0;) {
            check(tag == 1, "expected TAG_Byte");
            String name = in.readUTF();
            int value = in.readUnsignedByte();
            check(value <= 1, "invalid boolean");
            check(result.put(name, value == 1) == null, "duplicate field");
        }
        check(in.available() == 0, "trailing bytes");
        return result;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
