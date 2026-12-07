package com.rieno.gadgetsandgizmos.lib.multiblock;

// Scale per-member budgets linearly and visual reach by the assembled volume's linear size.
public final class MultiblockScale{
    private MultiblockScale(){}
    public static double total(double perMember, int members){
        if(members < 1 || !Double.isFinite(perMember) || perMember < 0) throw new IllegalArgumentException("A finite budget and positive member count are required");
        return Math.min(Double.MAX_VALUE,perMember * members);
    }
    public static int boundedTotal(int perMember, int members){
        if(perMember < 0 || members < 1) throw new IllegalArgumentException("A nonnegative budget and positive member count are required");
        return (int)Math.min(Integer.MAX_VALUE,(long)perMember * members);
    }
    public static double linearSize(int members){
        if(members < 1) throw new IllegalArgumentException("A positive member count is required");
        return Math.cbrt(members);
    }
}
