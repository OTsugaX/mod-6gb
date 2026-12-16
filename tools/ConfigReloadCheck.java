package com.rustboost.opt;

import java.util.Properties;

public final class ConfigReloadCheck {
    public static void main(String[] args) {
        Properties props = new Properties();
        for (String raw : new String[]{"NaN", "Infinity", "-Infinity", "1e999", "", "abc"}) {
            props.setProperty("cullRadius", raw);
            require(TuningConfig.parseDouble(props, "cullRadius", 96) == 96, raw);
        }
        props.setProperty("cullRadius", " 64.5 ");
        require(TuningConfig.parseDouble(props, "cullRadius", 96) == 64.5, "valid radius");

        Profiles.select("leve");
        Profiles.applyConfig("");
        require(Profiles.current() == null && !Profiles.takePending(), "clear pending profile");
        Profiles.applyConfig("medio");
        require(Profiles.current() == Profiles.MEDIO && !Profiles.takePending(), "load saved profile");
        Profiles.applyConfig("invalid");
        require(Profiles.configName().isEmpty(), "clear unknown profile");
        System.out.println("PASS: numeric settings and profile reload");
    }

    private static void require(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
}
