package com.qiushui1012.mod.multiyggdrasil.source;

import lombok.Getter;

import java.util.List;

@Getter
public abstract class BaseYggdrasilSource implements Comparable<BaseYggdrasilSource> {
    protected final String name;
    protected final int ordinal;

    protected BaseYggdrasilSource(String name, int ordinal) {
        this.name = name;
        this.ordinal = ordinal;
    }

    public abstract YggdrasilSourceType getType();

    public abstract String getSessionRoot();

    public abstract String getServicesRoot();

    public abstract String getProfilesRoot();

    public abstract List<String> serialize();

    @Override
    public int compareTo(BaseYggdrasilSource that) {
        return Integer.compare(this.ordinal, that.ordinal);
    }
}
