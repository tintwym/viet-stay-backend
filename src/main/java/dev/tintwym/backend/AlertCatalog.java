package dev.tintwym.backend;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Seed calendar for Vietnam public holidays + travel notices (in-app alerts). */
final class AlertCatalog {
    private AlertCatalog() {}

    static List<AppAlert> all() {
        List<AppAlert> rows = new ArrayList<>();
        // —— 2026 ——
        rows.add(holiday(
            "vn-2026-new-year",
            "2026-01-01",
            "2026-01-01",
            "Vietnam New Year’s Day",
            "ဗီယက်နမ် နှစ်သစ်ကူးနေ့",
            "Banks and many offices close. Grab still runs; book stays early if you arrive this week.",
            "ဘဏ်နှင့် ရုံးများ ပိတ်တတ်သည်။ Grab ရနိုင်သေးသည် — ဤအပတ် ရောက်ရင် တည်းခိုရာ စောစောစာရင်းသွင်းပါ။"));
        rows.add(holiday(
            "vn-2026-tet",
            "2026-02-14",
            "2026-02-20",
            "Tết (Lunar New Year) holiday week",
            "တက် (လဆန်းနှစ်သစ်) ရုံးပိတ်အပတ်",
            "Vietnam’s biggest holiday. Intercity transport and popular stays sell out — confirm bookings and expect higher rates. Many family restaurants pause; tourist spots stay open with shorter hours.",
            "ဗီယက်နမ်၏ အကြီးဆုံးပိတ်ရက်။ မြို့ကြားယာဉ်နှင့် လူကြိုက်များသော တည်းခိုရာများ ပြည့်တတ် — ကြိုတင်အတည်ပြုပြီး စျေးနှုန်းမြင့်နိုင်သည်။ မိသားစု စားသောက်ဆိုင်များ ခေတ္တပိတ်တတ်သည်။"));
        rows.add(travel(
            "vn-2026-tet-tip",
            "2026-02-01",
            "2026-02-13",
            "Plan ahead for Tết week",
            "တက်အပတ်အတွက် ကြိုတင်စီစဉ်ပါ",
            "If your trip overlaps mid-February, lock in Da Nang stays and day tours now. We can suggest open kitchens and quieter beaches during Tết.",
            "ဖေဖော်ဝါရီလလယ်နှင့် ထပ်နေရင် ဒါနန်းတည်းခိုရာနှင့် တစ်နေ့ခရီးများကို အခု စာရင်းသွင်းပါ။ တက်ကာလတွင် ဖွင့်ထားသော စားသောက်ဆိုင်နှင့် အေးဆေးကမ်းခြေများကို အကြံပေးနိုင်သည်။"));
        rows.add(holiday(
            "vn-2026-hung-kings",
            "2026-04-26",
            "2026-04-26",
            "Giỗ Tổ Hùng Vương (Hung Kings)",
            "ဟွန်းဘုရင်များ အမှတ်တရနေ့",
            "National holiday — some offices closed. Da Nang beaches and tours usually run as normal.",
            "အမျိုးသားပိတ်ရက် — ရုံးအချို့ပိတ်။ ဒါနန်းကမ်းခြေနှင့် ခရီးစဉ်များ ပုံမှန်လည်ပတ်တတ်သည်။"));
        rows.add(holiday(
            "vn-2026-reunification-labor",
            "2026-04-30",
            "2026-05-03",
            "Reunification Day & Labor Day long weekend",
            "ပြန်လည်ပေါင်းစည်းရေးနှင့် အလုပ်သမားနေ့ ရက်ရှည်",
            "30 Apr–1 May (and bridging days) are peak domestic travel. Book My Khe / Hoi An day trips early; expect crowded cable cars at Ba Na.",
            "ဧပြီ ၃၀–မေ ၁ (နှင့် ချိတ်ဆက်ရက်များ) ပြည်တွင်းခရီး အမြင့်ဆုံး။ မီခေ / ဟွိုင်အန် နေ့ခရီး စောစောစာရင်းသွင်းပါ — ဘာန်နာ ကြိုးတိုင် လူများနိုင်သည်။"));
        rows.add(holiday(
            "vn-2026-national-day",
            "2026-09-02",
            "2026-09-02",
            "Vietnam National Day",
            "ဗီယက်နမ် အမျိုးသားနေ့",
            "Public holiday with city celebrations. Hotels fill fast on the coast — inquire early if you need a Da Nang stay.",
            "အများပြည်သူပိတ်ရက်၊ မြို့ပွဲများရှိသည်။ ကမ်းရိုးတန်း ဟိုတယ်များ မြန်မြန်ပြည့် — ဒါနန်းတည်းခိုလိုရင် စောစောမေးမြန်းပါ။"));

        // —— 2027 ——
        rows.add(holiday(
            "vn-2027-new-year",
            "2027-01-01",
            "2027-01-01",
            "Vietnam New Year’s Day",
            "ဗီယက်နမ် နှစ်သစ်ကူးနေ့",
            "Public holiday. Transport and tourist services still operate; confirm late check-ins with your host.",
            "အများပြည်သူပိတ်ရက်။ ယာဉ်နှင့် ခရီးသွား ဝန်ဆောင်မှုများ လည်ပတ်နိုင်သေး — ညနက် check-in ကို အိမ်ရှင်နှင့် အတည်ပြုပါ။"));
        rows.add(holiday(
            "vn-2027-tet",
            "2027-02-05",
            "2027-02-11",
            "Tết (Lunar New Year) holiday week",
            "တက် (လဆန်းနှစ်သစ်) ရုံးပိတ်အပတ်",
            "Expect sold-out flights and stays around early February. Message us if you need a flexible Da Nang base during Tết.",
            "ဖေဖော်ဝါရီအစောပိုင်း လေယာဉ်နှင့် တည်းခိုရာများ ပြည့်တတ်သည်။ တက်ကာလတွင် ဒါနန်းအခြေစိုက် လိုရင် ကျွန်ုပ်တို့ကို စာပို့ပါ။"));
        rows.add(holiday(
            "vn-2027-hung-kings",
            "2027-04-16",
            "2027-04-16",
            "Giỗ Tổ Hùng Vương (Hung Kings)",
            "ဟွန်းဘုရင်များ အမှတ်တရနေ့",
            "National holiday. Most Da Nang day tours still run; offices may be closed.",
            "အမျိုးသားပိတ်ရက်။ ဒါနန်း တစ်နေ့ခရီးများ အများအားဖြင့် လည်ပတ် — ရုံးများ ပိတ်နိုင်သည်။"));
        rows.add(holiday(
            "vn-2027-reunification-labor",
            "2027-04-30",
            "2027-05-02",
            "Reunification Day & Labor Day long weekend",
            "ပြန်လည်ပေါင်းစည်းရေးနှင့် အလုပ်သမားနေ့ ရက်ရှည်",
            "Peak domestic travel again. Reserve stays and Ba Na / Cham Island seats before the weekend rush.",
            "ပြည်တွင်းခရီး ထပ်မံအမြင့်ဆုံး။ ရုံးပိတ်မတိုင်မီ တည်းခိုရာနှင့် ဘာန်နာ / ချမ်းကျွန်း ထိုင်ခုံများ စာရင်းသွင်းပါ။"));
        rows.add(holiday(
            "vn-2027-national-day",
            "2027-09-02",
            "2027-09-02",
            "Vietnam National Day",
            "ဗီယက်နမ် အမျိုးသားနေ့",
            "Public holiday. Coastal stays and fireworks nights book up — inquire early.",
            "အများပြည်သူပိတ်ရက်။ ကမ်းရိုးတန်း တည်းခိုနှင့် မီးရှူးညများ ပြည့်တတ် — စောစောမေးမြန်းပါ။"));

        return List.copyOf(rows);
    }

    /** Alerts whose date range overlaps [from, to] inclusive. */
    static List<AppAlert> overlapping(LocalDate from, LocalDate to) {
        return all().stream()
            .filter(alert -> !LocalDate.parse(alert.endDate()).isBefore(from)
                && !LocalDate.parse(alert.startDate()).isAfter(to))
            .sorted(Comparator.comparing(AppAlert::startDate))
            .toList();
    }

    private static AppAlert holiday(
        String id,
        String start,
        String end,
        String titleEn,
        String titleMy,
        String bodyEn,
        String bodyMy
    ) {
        return new AppAlert(
            id,
            "holiday",
            new LocalizedString(titleEn, titleMy),
            new LocalizedString(bodyEn, bodyMy),
            start,
            end,
            "warn"
        );
    }

    private static AppAlert travel(
        String id,
        String start,
        String end,
        String titleEn,
        String titleMy,
        String bodyEn,
        String bodyMy
    ) {
        return new AppAlert(
            id,
            "travel",
            new LocalizedString(titleEn, titleMy),
            new LocalizedString(bodyEn, bodyMy),
            start,
            end,
            "info"
        );
    }
}
