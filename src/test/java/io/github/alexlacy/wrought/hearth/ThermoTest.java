package io.github.alexlacy.wrought.hearth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/** Thermo computes what thermo.py computes: every check table in hearth_data.json, to 1 J. */
class ThermoTest {
    static final double[] T = Thermo.doubles(Thermo.D.getAsJsonArray("check_T"));

    static void table(String key, BiFunction<String, Double, Double> g) {
        for (var e : Thermo.D.getAsJsonObject(key).entrySet()) {
            JsonArray want = e.getValue().getAsJsonArray();
            for (int i = 0; i < T.length; i++)
                assertEquals(want.get(i).getAsDouble(), g.apply(e.getKey(), T[i]), 1.0, key + " " + e.getKey() + " at " + T[i] + " K");
        }
    }

    @Test
    void solidsSlagMatte() {
        table("check_g_solid", Thermo::gSolid);
        table("check_g_slag_std", Thermo::gSlagStd);
        table("check_g_matte_std", Thermo::gMatteStd);
    }

    @Test
    void referencesAndMetalPhases() {
        table("check_g_ref", Thermo::gRef);
        table("check_ug", (k, t) -> {
            String[] p = k.split("\\|");
            return Thermo.ug(p[0], p[1], t);
        });
    }

    @Test
    void gas() {
        Set<String> els = new HashSet<>(Thermo.AM.keySet());
        for (var e : Thermo.D.getAsJsonObject("check_gas").entrySet()) {
            double t = Double.parseDouble(e.getKey());
            List<Thermo.GasSpecies> got = Thermo.gasSpecies(els, t);
            JsonArray want = e.getValue().getAsJsonArray();
            assertEquals(want.size(), got.size(), "gas species at " + t);
            for (int i = 0; i < want.size(); i++) {
                JsonArray w = want.get(i).getAsJsonArray();
                assertEquals(w.get(0).getAsString(), got.get(i).name());
                assertEquals(w.get(2).getAsDouble(), got.get(i).g(), 1.0, w.get(0).getAsString() + " at " + t);
            }
        }
        JsonArray b = Thermo.D.getAsJsonArray("check_co2_co_boudouard");
        for (int i = 0; i < T.length; i++) assertEquals(b.get(i).getAsDouble(), Thermo.co2CoBoudouard(T[i]), 1e-6 * b.get(i).getAsDouble());
        for (JsonElement x : Thermo.D.getAsJsonArray("check_mu_c_gas")) {
            JsonArray a = x.getAsJsonArray();
            assertEquals(a.get(2).getAsDouble(), Thermo.muCGas(a.get(0).getAsDouble(), a.get(1).getAsDouble()), 1.0);
        }
    }
}
