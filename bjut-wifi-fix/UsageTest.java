package org.bjutfix;

public final class UsageTest {
    private static final String TODAY = "2026-12-07";
    private static final String CYCLE = "\n计费周期：2026-12-01 至 2026-12-31";
    private static final String METERED = "1,024 MB\n已用流量\n39 GB\n可用流量\n套 餐：本科生默认套餐" + CYCLE;

    private static Usage expect(String text, Usage.Kind kind) {
        Usage usage = Usage.parse(text, TODAY);
        if (usage.kind != kind) throw new AssertionError("Expected " + kind + ", got " + usage.kind + " for " + text);
        return usage;
    }

    public static void main(String[] args) {
        Usage regular = expect(METERED, Usage.Kind.METERED);
        if (regular.used != 1024 || regular.available != 39936 || regular.percent() != 2.5) throw new AssertionError();
        Usage bareZero = expect("已用流量：0 MB\n可用流量：0 MB", Usage.Kind.UNKNOWN);
        if (bareZero.used != 0 || bareZero.available != 0) throw new AssertionError();
        expect("已用流量：100 MB\n可用流量：0 MB\n套餐：纯流量计费套餐", Usage.Kind.NO_INCLUDED_QUOTA);
        expect(METERED + "\n套餐内流量额度：0 GB", Usage.Kind.NO_INCLUDED_QUOTA);
        expect("1 MB\n已用流量\n不限量\n可用流量", Usage.Kind.UNLIMITED);
        Usage unlimited = expect("已用流量：1 TB\n套餐：150元包月不限量套餐" + CYCLE
                + "\n当月网费：150 元", Usage.Kind.PLAN_UNLIMITED);
        if (unlimited.used != 1024 * 1024 || unlimited.available != null) throw new AssertionError();
        expect(METERED + "\n当月累计网费：149.99 元", Usage.Kind.METERED);
        expect(METERED + "\n当月累计网费：150.00 元", Usage.Kind.MONTHLY_CAP);
        expect(METERED + "\n150.10 元\n本月网费", Usage.Kind.MONTHLY_CAP);
        expect(METERED + "\n本月网费：150 元\n当月网费：149 元", Usage.Kind.METERED);
        expect(METERED + "\n充值金额：150 元\n消费保护：150 元\n账户余额：150 元", Usage.Kind.METERED);
        expect(METERED + "\n本月网费：-150 元", Usage.Kind.METERED);
        expect(METERED + "\n在线信息\n历史记录\n本月网费：150 元", Usage.Kind.METERED);
        expect(METERED.replace(CYCLE, "") + "\n本月网费：150 元", Usage.Kind.METERED);
        if (Usage.parse(METERED + "\n本月网费：150 元", "2027-01-01").kind != Usage.Kind.METERED) {
            throw new AssertionError("The previous billing cycle must not activate the cap");
        }
        Usage partial = expect("已用流量：1 MB\n套餐：本科生默认套餐", Usage.Kind.UNKNOWN);
        if (partial.used != 1 || partial.available != null) throw new AssertionError();
        System.out.println("OK: numeric quota, partial data, no allowance, unlimited plans, verified monthly cap and month rollover.");
    }
}
