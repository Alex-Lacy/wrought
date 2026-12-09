package io.github.alexlacy.wrought.chem;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Parses a chemical formula such as {@code Cu2CO3(OH)2} into atom counts, and turns it into element mass fractions. */
public final class Formula {
    private Formula() {}

    /** Atoms of each element in one formula unit, in order of first appearance. */
    public static Map<String, Integer> atoms(String formula) {
        int[] at = {0};
        Map<String, Integer> out = group(formula, at);
        if (at[0] != formula.length()) throw new IllegalArgumentException("Unmatched ')' in " + formula);
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, Integer> group(String f, int[] at) {
        Map<String, Integer> out = new LinkedHashMap<>();
        while (at[0] < f.length()) {
            char c = f.charAt(at[0]);
            if (c == '(') {
                at[0]++;
                Map<String, Integer> inner = group(f, at);
                if (at[0] >= f.length() || f.charAt(at[0]) != ')') throw new IllegalArgumentException("Unclosed '(' in " + f);
                at[0]++;
                int n = count(f, at);
                inner.forEach((el, k) -> out.merge(el, k * n, Integer::sum));
            } else if (c == ')') {
                return out;
            } else if (Character.isUpperCase(c)) {
                int start = at[0]++;
                while (at[0] < f.length() && Character.isLowerCase(f.charAt(at[0]))) at[0]++;
                String el = f.substring(start, at[0]);
                if (!Element.known(el)) throw new IllegalArgumentException("Unknown element " + el + " in " + f);
                out.merge(el, count(f, at), Integer::sum);
            } else {
                throw new IllegalArgumentException("Unexpected '" + c + "' in " + f);
            }
        }
        return out;
    }

    private static int count(String f, int[] at) {
        int start = at[0];
        while (at[0] < f.length() && Character.isDigit(f.charAt(at[0]))) at[0]++;
        return start == at[0] ? 1 : Integer.parseInt(f.substring(start, at[0]));
    }

    /** Molar mass in g/mol. */
    public static double molarMass(String formula) {
        double total = 0;
        for (var e : atoms(formula).entrySet()) total += Element.weight(e.getKey()) * e.getValue();
        return total;
    }

    /** Mass fraction of each element in the compound, summing to 1. */
    public static Map<String, Double> massFractions(String formula) {
        Map<String, Integer> atoms = atoms(formula);
        double total = 0;
        for (var e : atoms.entrySet()) total += Element.weight(e.getKey()) * e.getValue();
        Map<String, Double> out = new LinkedHashMap<>();
        for (var e : atoms.entrySet()) out.put(e.getKey(), Element.weight(e.getKey()) * e.getValue() / total);
        return Collections.unmodifiableMap(out);
    }
}
