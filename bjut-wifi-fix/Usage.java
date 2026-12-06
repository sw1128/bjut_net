package org.bjutfix;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Usage {
    enum Kind { METERED, NO_INCLUDED_QUOTA, PLAN_UNLIMITED, MONTHLY_CAP, UNLIMITED, UNKNOWN }

    private static final String NUMBER = "(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]+)?";
    private static final String AMOUNT = NUMBER + "\\s*(?:TB|GB|MB|KB)";
    private static final String UNLIMITED = "(?:不限(?:流量|量)|无限(?:流量|量)?|∞)";
    private static final String CYCLE = "计费周期\\s*[:：]?\\s*(\\d{4}-\\d{2}-\\d{2})\\s*至\\s*(\\d{4}-\\d{2}-\\d{2})";
    private static final String MONTHLY_FEE = "(?:本月|当月)\\s*(?:(?:累计|已扣|实付)\\s*)?(?:网费|校园网费用)";
    private static final BigDecimal CAP = new BigDecimal("150");

    final Double used, available;
    final Kind kind;

    private Usage(Double used, Double available, Kind kind) {
        this.used = used;
        this.available = available;
        this.kind = kind;
    }

    private static String value(String text, String label, String token, boolean valueFirst) {
        String left = "(?<![\\d.,+-])";
        String right = "(?![\\d.,])";
        Matcher match = Pattern.compile(valueFirst
                ? left + "(" + token + ")" + right + "\\s*" + label + "(?=\\s|[:：]|$)"
                : label + "\\s*[:：]?\\s*" + left + "(" + token + ")" + right,
                Pattern.CASE_INSENSITIVE).matcher(text);
        return match.find() ? match.group(1) : null;
    }

    private static Double megabytes(String token) {
        if (token == null) return null;
        Matcher match = Pattern.compile("(" + NUMBER + ")\\s*(TB|GB|MB|KB)",
                Pattern.CASE_INSENSITIVE).matcher(token);
        if (!match.matches()) return null;
        double value = Double.parseDouble(match.group(1).replace(",", ""));
        switch (match.group(2).toUpperCase(Locale.ROOT)) {
            case "TB": value *= 1024 * 1024; break;
            case "GB": value *= 1024; break;
            case "KB": value /= 1024; break;
            default: break;
        }
        return Double.isInfinite(value) ? null : value;
    }

    private static boolean currentCycle(String text, String today) {
        Matcher cycle = Pattern.compile(CYCLE).matcher(text);
        if (!cycle.find()) return false;
        String start = cycle.group(1), end = cycle.group(2);
        return start.compareTo("2026-12-01") >= 0 && start.startsWith(today.substring(0, 7))
                && start.compareTo(today) <= 0 && end.compareTo(today) >= 0;
    }

    private static boolean hasReachedCap(String text) {
        String money = "(" + NUMBER + ")\\s*元";
        String lineStart = "(?:^|\\n)[^\\S\\n]*";
        String lineEnd = "[^\\S\\n]*(?=\\n|$)";
        Pattern[] formats = {
            Pattern.compile(lineStart + MONTHLY_FEE + "\\s*[:：]?\\s*(?:[¥￥]\\s*)?" + money + lineEnd),
            Pattern.compile(lineStart + "(?:[¥￥]\\s*)?" + money + "[^\\S\\n]*\\n[^\\S\\n]*"
                    + MONTHLY_FEE + lineEnd)
        };
        BigDecimal reported = null;
        for (Pattern format : formats) {
            Matcher fee = format.matcher(text);
            while (fee.find()) {
                BigDecimal amount = new BigDecimal(fee.group(1).replace(",", ""));
                if (reported != null && reported.compareTo(amount) != 0) return false;
                reported = amount;
            }
        }
        return reported != null && reported.compareTo(CAP) >= 0;
    }

    static String billingDate() {
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        date.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return date.format(new Date());
    }

    static Usage parse(String visibleText, String today) {
        String summary = visibleText.replace('\u00a0', ' ').replace('\u3000', ' ');
        Matcher firstField = Pattern.compile("已用流量|可用流量|计费周期").matcher(summary);
        if (firstField.find()) {
            Matcher detail = Pattern.compile("在线信息|历史记录|预约套餐日志|消费记录|充值记录|账单明细").matcher(summary);
            if (detail.find(firstField.end())) summary = summary.substring(0, detail.start());
        }
        Matcher plan = Pattern.compile("(?:^|\\n)\\s*套\\s*餐\\s*[:：]\\s*([^\\r\\n]{1,60})").matcher(summary);
        String currentPlan = plan.find() ? plan.group(1).trim() : "";
        String usedLabel = "已用流量", leftLabel = "可用流量";
        String leftToken = "(?:" + AMOUNT + "|" + UNLIMITED + "|[-—]+)";
        String usedBefore = value(summary, usedLabel, AMOUNT, true);
        String leftBefore = value(summary, leftLabel, leftToken, true);
        String usedAfter = value(summary, usedLabel, AMOUNT, false);
        String leftAfter = value(summary, leftLabel, leftToken, false);
        boolean before = (usedBefore == null ? 0 : 1) + (leftBefore == null ? 0 : 1)
                >= (usedAfter == null ? 0 : 1) + (leftAfter == null ? 0 : 1);
        Double used = megabytes(before ? usedBefore : usedAfter);
        String left = before ? leftBefore : leftAfter;
        Double available = megabytes(left);
        if (Pattern.compile("不限(?:流量|量)|无限(?:流量|量)").matcher(currentPlan).find()) {
            return new Usage(used, null, Kind.PLAN_UNLIMITED);
        }
        if (currentCycle(summary, today) && hasReachedCap(summary)) {
            return new Usage(used, null, Kind.MONTHLY_CAP);
        }
        if (left != null && left.matches(UNLIMITED)) return new Usage(used, null, Kind.UNLIMITED);

        String allowance = value(summary, "套餐内流量额度", AMOUNT, false);
        Double included = megabytes(allowance != null ? allowance : value(summary, "套餐内流量额度", AMOUNT, true));
        if (currentPlan.contains("纯流量计费") || (included != null && included == 0)) {
            return new Usage(used, available, Kind.NO_INCLUDED_QUOTA);
        }
        if (used != null && available != null && used + available > 0 && !Double.isInfinite(used + available)) {
            return new Usage(used, available, Kind.METERED);
        }
        return new Usage(used, available, Kind.UNKNOWN);
    }

    double percent() { return 100 * used / (used + available); }
}
