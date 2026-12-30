package dev.tintwym.backend;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Vietnamese catalog copy + tour baseCity / season notes / homestay Grab tips. */
final class CatalogVi {
    private CatalogVi() {}

    private record ViTriple(String title, String region, String summary) {}

    private record HomestayVi(String title, String city, String neighborhood, String summary) {}

    private record TourMeta(String baseCity, LocalizedString seasonNote, ViTriple vi) {}

    private static final Map<String, TourMeta> TOUR_META = tourMeta();

    private static final Map<String, HomestayVi> HOMESTAY_VI = homestayVi();

    private static final Map<String, String> HOMESTAY_GRAB_VI = homestayGrabVi();

    private static final Map<String, ViTriple> PACKAGE_VI = packageVi();

    static List<Tour> applyTours(List<Tour> seed) {
        return seed.stream().map(tour -> applyTour(tour, null)).toList();
    }

    static List<Homestay> applyHomestays(List<Homestay> seed) {
        return seed.stream().map(stay -> applyHomestay(stay, null)).toList();
    }

    static List<TravelPackage> applyPackages(List<TravelPackage> seed) {
        return seed.stream().map(pkg -> applyPackage(pkg, null)).toList();
    }

    /** Fills built-in copy on possibly edited listings without overwriting staff changes. */
    static List<Tour> mergeTours(List<Tour> tours, List<Tour> seeds) {
        Map<String, Tour> bySlug = index(seeds, Tour::slug);
        return tours.stream().map(tour -> applyTour(tour, bySlug.get(tour.slug()))).toList();
    }

    static List<Homestay> mergeHomestays(List<Homestay> stays, List<Homestay> seeds) {
        Map<String, Homestay> bySlug = index(seeds, Homestay::slug);
        return stays.stream().map(stay -> applyHomestay(stay, bySlug.get(stay.slug()))).toList();
    }

    static List<TravelPackage> mergePackages(List<TravelPackage> packages, List<TravelPackage> seeds) {
        Map<String, TravelPackage> bySlug = index(seeds, TravelPackage::slug);
        return packages.stream().map(pkg -> applyPackage(pkg, bySlug.get(pkg.slug()))).toList();
    }

    private static <T> Map<String, T> index(List<T> items, java.util.function.Function<T, String> slug) {
        Map<String, T> out = new HashMap<>();
        items.forEach(item -> out.put(slug.apply(item), item));
        return out;
    }

    private static Tour applyTour(Tour tour, Tour seed) {
        TourMeta meta = TOUR_META.get(tour.slug());
        LocalizedString title = meta == null ? tour.title() : withVi(tour.title(), seed == null ? null : seed.title(), meta.vi().title());
        LocalizedString region = meta == null ? tour.region() : withVi(tour.region(), seed == null ? null : seed.region(), meta.vi().region());
        LocalizedString summary = meta == null ? tour.summary() : withVi(tour.summary(), seed == null ? null : seed.summary(), meta.vi().summary());
        String baseCity = tour.baseCity();
        LocalizedString seasonNote;
        if (meta == null) {
            seasonNote = CatalogViDetails.fill(tour.seasonNote());
        } else {
            if (seed == null || baseCity == null || baseCity.isBlank()) baseCity = meta.baseCity();
            seasonNote = seed == null ? meta.seasonNote() : keepOrBuiltIn(tour.seasonNote(), meta.seasonNote());
        }
        return new Tour(
            tour.slug(),
            title,
            region,
            summary,
            tour.days(),
            tour.priceFromUsd(),
            tour.image(),
            CatalogViDetails.fill(tour.imageAlt()),
            CatalogViDetails.fillAll(tour.inclusions()),
            CatalogViDetails.fillDays(tour.itinerary()),
            baseCity,
            seasonNote
        );
    }

    private static Homestay applyHomestay(Homestay stay, Homestay seed) {
        HomestayVi vi = HOMESTAY_VI.get(stay.slug());
        LocalizedString grab = grabTip(stay.slug());
        if (grab != null && seed != null) grab = keepOrBuiltIn(stay.grabTip(), grab);
        return new Homestay(
            stay.slug(),
            vi != null ? withVi(stay.title(), seed == null ? null : seed.title(), vi.title()) : stay.title(),
            vi != null ? withVi(stay.city(), seed == null ? null : seed.city(), vi.city()) : stay.city(),
            vi != null ? withVi(stay.neighborhood(), seed == null ? null : seed.neighborhood(), vi.neighborhood()) : stay.neighborhood(),
            vi != null ? withVi(stay.summary(), seed == null ? null : seed.summary(), vi.summary()) : stay.summary(),
            stay.nightsHint(),
            stay.priceFromUsd(),
            stay.maxGuests(),
            stay.bedrooms(),
            stay.beds(),
            stay.bathrooms(),
            stay.propertyType(),
            stay.lat(),
            stay.lng(),
            stay.image(),
            CatalogViDetails.fill(stay.imageAlt()),
            stay.photos(),
            stay.rating(),
            stay.reviewCount(),
            CatalogViDetails.fillAll(stay.amenities()),
            stay.tags(),
            CatalogViDetails.fill(stay.hostNotes()),
            CatalogViDetails.fill(stay.gettingHere()),
            grab != null ? grab : CatalogViDetails.fill(stay.grabTip()),
            stay.stayType()
        );
    }

    private static TravelPackage applyPackage(TravelPackage pkg, TravelPackage seed) {
        ViTriple vi = PACKAGE_VI.get(pkg.slug());
        return new TravelPackage(
            pkg.slug(),
            vi != null ? withVi(pkg.title(), seed == null ? null : seed.title(), vi.title()) : pkg.title(),
            vi != null ? withVi(pkg.region(), seed == null ? null : seed.region(), vi.region()) : pkg.region(),
            vi != null ? withVi(pkg.summary(), seed == null ? null : seed.summary(), vi.summary()) : pkg.summary(),
            CatalogViDetails.fill(pkg.pullQuote()),
            pkg.nightsHint(),
            pkg.daysHint(),
            pkg.priceFromUsd(),
            pkg.image(),
            CatalogViDetails.fill(pkg.imageAlt()),
            pkg.items(),
            CatalogViDetails.fillAll(pkg.highlights()),
            pkg.inquiryOpen(),
            CatalogViDetails.fill(pkg.opsNote())
        );
    }

    private static LocalizedString withVi(LocalizedString base, LocalizedString seed, String vi) {
        if (base.vi() != null && !base.vi().isBlank()) {
            return base;
        }
        // Built-in translations only fit the original English text.
        if (seed != null && !sameEnglish(base, seed)) {
            return base;
        }
        if (vi == null || vi.isBlank()) {
            return base;
        }
        return new LocalizedString(base.en(), base.my(), vi);
    }

    private static LocalizedString keepOrBuiltIn(LocalizedString value, LocalizedString builtIn) {
        if (value == null || value.en() == null || value.en().isBlank()) return builtIn;
        if (builtIn != null && sameEnglish(value, builtIn) && (value.vi() == null || value.vi().isBlank())) return builtIn;
        return CatalogViDetails.fill(value);
    }

    private static boolean sameEnglish(LocalizedString a, LocalizedString b) {
        return a.en() != null && b.en() != null && a.en().trim().equals(b.en().trim());
    }

    private static LocalizedString season(String en, String my, String vi) {
        return new LocalizedString(en, my, vi);
    }

    private static LocalizedString grabTip(String slug) {
        String vi = HOMESTAY_GRAB_VI.get(slug);
        if (vi == null) {
            return null;
        }
        String en =
            switch (slug) {
                case "my-khe-beach-loft" ->
                    "Grab to \"Vo Nguyen Giap / My Khe\" — motorcycle Grab is often fastest in beach traffic.";
                case "hai-chau-courtyard-flat" ->
                    "Grab to \"Han Market\" or the street name the host sends — cars drop at the building gate.";
                case "son-tra-garden-house" ->
                    "Book GrabCar for the Son Tra area; pin the villa before the uphill stretch.";
                case "airport-transit-studio" ->
                    "Grab from DAD arrivals — under 10 minutes; choose \"GrabBike\" only if you pack light.";
                case "han-river-balcony-apt" ->
                    "Grab to the building lobby on Bach Dang riverside — easy drop-off for Dragon Bridge walks.";
                case "my-an-family-villa" ->
                    "GrabCar fits families; ask for \"My An Beach\" district and the host will share the gate code.";
                case "an-thuong-cafe-room" ->
                    "GrabBike works from the airport; at night use the host pin in An Thuong lane behind the cafes.";
                case "non-nuoc-stone-studio" ->
                    "Grab to \"Marble Mountains\" area — allow extra time for the coastal road from downtown.";
                default -> "Grab works well in Da Nang — message the host for the best drop-off pin.";
            };
        String my =
            switch (slug) {
                case "my-khe-beach-loft" ->
                    "Grab ဖြင့် \"Vo Nguyen Giap / My Khe\" — ကမ်းခြေယာဉ်ကြာမှု၌ စကူတာ Grab မြန်တတ်သည်။";
                case "hai-chau-courtyard-flat" ->
                    "Grab ဖြင့် \"Han Market\" သို့မဟုတ် အိမ်ရှင် ပို့သော လမ်း — ကားဖြင့် အဆောက်အဦ ဝင်းပေါင်းတွင် ဆင်း။";
                case "son-tra-garden-house" ->
                    "ဆွန်ထရာဘက် GrabCar မှာပါ — တက်လမ်းမတိုင်မီ villa pin ထားပါ။";
                case "airport-transit-studio" ->
                    "လေဆိပ်မှ Grab — ၁၀ မိနစ်အောက်; ပစ္စည်းနည်းလျှင် GrabBike ရွေးနိုင်။";
                case "han-river-balcony-apt" ->
                    "ဟန်မြစ် ဘက်ဘောင်လမ်းက ဗိသုကာ ဧည့်ခန်းသို့ Grab — နဂါးတံတား လမ်းလျှောက်ရလွယ်။";
                case "my-an-family-villa" ->
                    "GrabCar မိသားစုအတွက် သင့်တော်; \"My An Beach\" နှင့် ဝင်းကုဒ် အိမ်ရှင်ထံမှ မေးပါ။";
                case "an-thuong-cafe-room" ->
                    "လေဆိပ်မှ GrabBike ရသည်; ညဘက် အန်ထွောင်လမ်း host pin သုံးပါ။";
                case "non-nuoc-stone-studio" ->
                    "Grab ဖြင့် \"Marble Mountains\" — မြို့လယ်မှ ကမ်းလမ်းသည် အချိန်ပိုယူနိုင်။";
                default -> "ဒါနန်းတွင် Grab ကောင်းသည် — ဆင်းချနေရာ pin အတွက် အိမ်ရှင်ကို ဆက်ပါ။";
            };
        return new LocalizedString(en, my, vi);
    }

    private static Map<String, TourMeta> tourMeta() {
        Map<String, TourMeta> map = new HashMap<>();
        map.put(
            "ha-long-sapa-loop",
            new TourMeta(
                "north",
                null,
                new ViTriple(
                    "Vòng Hạ Long & Sa Pa",
                    "Miền Bắc",
                    "Kayak vịnh, đêm trên thuyền gỗ, rồi bản núi và ruộng bậc thang.")));
        map.put(
            "hoi-an-hue-heritage",
            new TourMeta(
                "central",
                null,
                new ViTriple(
                    "Di sản Hội An & Huế",
                    "Duyên hải miền Trung",
                    "Phố cổ đèn lồng, may đo, kinh thành Huế và đạp xe quanh đầm phá.")));
        map.put(
            "mekong-delta-slow",
            new TourMeta(
                "mekong",
                null,
                new ViTriple(
                    "Ngày chậm miền Tây",
                    "Đồng bằng sông Cửu Long",
                    "Chợ nổi bình minh, thuyền vườn trái cây và một đêm homestay bên sông.")));
        map.put(
            "ba-na-hills-day",
            new TourMeta(
                "da-nang",
                season(
                    "Oct–Feb can be foggy on the summit — bring a light jacket. Rainy months may close outdoor walkways briefly.",
                    "အောက်တိုဘာ–ဖေဖော်ဝါရီ ထိပ်တွင် မြူမြ瓮နိုင် — အပေါ်အင်္ကျီ ယူပါ။ မိုးရာသီတွင် ပြင်ပလမ်းကြောင်း ခဏပိတ်နိုင်။",
                    "Tháng 10–2 thường sương mù trên đỉnh — mang áo khoác mỏng. Mùa mưa có thể đóng tạm lối đi ngoài trời."),
                new ViTriple(
                    "Tour Bà Nà Hills một ngày",
                    "Đà Nẵng",
                    "Cáp treo, làng Pháp, Cầu Vàng — xuất phát từ chỗ ở tại Đà Nẵng.")));
        map.put(
            "marble-non-nuoc",
            new TourMeta(
                "da-nang",
                season(
                    "Hot midday sun on the steps — start early. Light rain is fine; stones can be slick.",
                    "နေ့လည် နေရောင်ပြင်းတယ် — စောစော ထွက်ပါ။ မိုးဖွားနိုင်ပြီး ချောက်။",
                    "Trưa nắng gắt ở bậc đá — nên đi sớm. Mưa nhẹ vẫn được nhưng đá trơn."),
                new ViTriple(
                    "Ngũ Hành Sơn & Non Nước",
                    "Đà Nẵng",
                    "Chùa trong hang, tầm nhìn từ đỉnh núi và làng đá mỹ nghệ bên biển Non Nước.")));
        map.put(
            "son-tra-nature",
            new TourMeta(
                "da-nang",
                season(
                    "Best views on clear mornings; afternoon sea breeze is pleasant year-round.",
                    "ရာသီကြည်လင် နံနက်တွင် ရှုခင်းကောင်းဆုံး။ နေ့လည် ပင်လယ်လေ နှစ်စိမ်းလို လန်းဆန်း။",
                    "Sáng trời trong đẹp nhất; gió biển chiều dễ chịu quanh năm."),
                new ViTriple(
                    "Thiên nhiên Sơn Trà & điểm ngắm",
                    "Bán đảo Sơn Trà",
                    "Đường rừng, tượng Phật Bà và các vịnh yên trên bán đảo Sơn Trà.")));
        map.put(
            "hai-van-lang-co",
            new TourMeta(
                "da-nang",
                season(
                    "Pass clouds roll in fast — drivers pause for photos when safe. Lang Co swim depends on chop.",
                    "လမ်းပေါ် မြွေမှုပျက်မြန် — လုံခြုံမှ ရှုခင်းရပ်။ လအင်္ကို ရေကူးက ရေလှိုင်းအပေါ် မူတည်။",
                    "Mây đèo đổ nhanh — dừng chụp khi an toàn. Tắm Lăng Cô tùy sóng."),
                new ViTriple(
                    "Đèo Hải Vân & Lăng Cô",
                    "Duyên hải miền Trung",
                    "Đèo ôm biển, pháo đài cũ và trưa bên đầm Lăng Cô.")));
        map.put(
            "my-son-sanctuary",
            new TourMeta(
                "da-nang",
                season(
                    "Start early to beat heat and crowds. Summer storms are usually brief in the valley.",
                    "အပူနှင့် လူမှုကို ရှောင်ရန် စောထွက်ပါ။ ချောင်းဝှမ်း မိုးသည် အများအားဖြင့် တိုတို။",
                    "Đi sớm tránh nắng và đông. Mưa rào hè thường ngắn trong thung lũng."),
                new ViTriple(
                    "Một ngày Mỹ Sơn",
                    "Đà Nẵng · Hội An",
                    "Tháp Chăm trong sương sớm, đường thung lũng từ Đà Nẵng hoặc Hội An.")));
        map.put(
            "cham-island-boat",
            new TourMeta(
                "da-nang",
                season(
                    "Boats cancel in rough seas (often Oct–Dec squalls). We reschedule or suggest Marble Mountains if needed.",
                    "ရေလှိုင်ပြင်းတွင် လှေရပ်တတ် (အောက်တိုဘာ–ဒီဇင်ဘာ)။ လိုပါက ရက်ပြောင်း သို့မဟုတ် Ngũ Hành Sơn အကြံပြု။",
                    "Biển động thì hủy tàu (hay gặp tháng 10–12). Đổi ngày hoặc gợi ý Ngũ Hành Sơn nếu cần."),
                new ViTriple(
                    "Một ngày đảo Cù Lao Chàm",
                    "Đà Nẵng · Hội An",
                    "Tàu tốc độ ra Cù Lao Chàm, lặn ngắm san hô và trưa hải sản.")));
        map.put(
            "da-nang-food-walk",
            new TourMeta(
                "da-nang",
                season(
                    "Evening tours shine year-round; bring a fan in summer and a light raincoat in wet weeks.",
                    "ညလှည့်ခရီး နှစ်စိမ်းလို လှပ် — နွေတွင် ပန်ကာ၊ မိုးရာသီတွင်ပုပ်ကာ ပါသွားပါ။",
                    "Tour buổi tối quanh năm đẹp — hè mang quạt, tuần mưa mang áo mưa mỏng."),
                new ViTriple(
                    "Ẩm thực & chợ Đà Nẵng",
                    "Đà Nẵng",
                    "Tối bên sông Hàn, chợ và hẻm mì với hướng dẫn viên địa phương.")));
        return Map.copyOf(map);
    }

    private static Map<String, HomestayVi> homestayVi() {
        Map<String, HomestayVi> map = new HashMap<>();
        map.put(
            "my-khe-beach-loft",
            new HomestayVi(
                "Loft bãi biển Mỹ Khê",
                "Đà Nẵng",
                "Mỹ Khê",
                "Loft sáng, hai phút tới cát — dạo bình minh và cà phê buổi sáng."));
        map.put(
            "hai-chau-courtyard-flat",
            new HomestayVi(
                "Căn hộ sân trong Hải Châu",
                "Đà Nẵng",
                "Hải Châu",
                "Căn có sân trong trung tâm — đi bộ tới chợ và quán bên sông Hàn."));
        map.put(
            "son-tra-garden-house",
            new HomestayVi(
                "Nhà vườn Sơn Trà",
                "Đà Nẵng",
                "Sơn Trà",
                "Nhà vườn gần bán đảo — đêm yên, hồ bơi riêng, sáng dễ lên Sơn Trà."));
        map.put(
            "airport-transit-studio",
            new HomestayVi(
                "Studio gần sân bay",
                "Đà Nẵng",
                "Hòa Vang",
                "Studio gọn cạnh DAD — đêm đến muộn hoặc chuyến sớm."));
        map.put(
            "han-river-balcony-apt",
            new HomestayVi(
                "Căn gần sông Hàn",
                "Đà Nẵng",
                "Hải Châu",
                "Căn sáng tại Hải Châu — đi bộ tới Cầu Rồng và đường ven sông Hàn."));
        map.put(
            "my-an-family-villa",
            new HomestayVi(
                "Villa gia đình Mỹ An",
                "Đà Nẵng",
                "Mỹ An",
                "Villa rộng cho gia đình — hồ bơi và vài phút tới biển Mỹ An."));
        map.put(
            "an-thuong-cafe-room",
            new HomestayVi(
                "Phòng trên phố cà phê An Thượng",
                "Đà Nẵng",
                "Mỹ Khê",
                "Phòng riêng trên phố cà phê — đi bộ khắp khu An Thượng."));
        map.put(
            "non-nuoc-stone-studio",
            new HomestayVi(
                "Studio đá Non Nước",
                "Đà Nẵng",
                "Ngũ Hành Sơn",
                "Studio yên bên Ngũ Hành Sơn — dễ ghép ngày Hội An."));
        return Map.copyOf(map);
    }

    private static Map<String, String> homestayGrabVi() {
        return Map.of(
            "my-khe-beach-loft",
                "Grab tới \"Võ Nguyên Giáp / Mỹ Khê\" — Grab xe máy thường nhanh khi kẹt xe ven biển.",
            "hai-chau-courtyard-flat",
                "Grab tới \"Chợ Hàn\" hoặc địa chỉ chủ nhà gửi — ô tô dừng trước cổng.",
            "son-tra-garden-house",
                "Nên GrabCar lên Sơn Trà; ghim vị trí nhà trước đoạn dốc.",
            "airport-transit-studio",
                "Grab từ khu đến sân bay DAD — dưới 10 phút; chỉ chọn GrabBike khi hành lý gọn.",
            "han-river-balcony-apt",
                "Grab tới sảnh tòa nhà bên Bạch Đằng — thuận đi bộ Cầu Rồng.",
            "my-an-family-villa",
                "GrabCar hợp gia đình; bảo tài xế khu \"biển Mỹ An\", chủ nhà sẽ gửi mã cổng.",
            "an-thuong-cafe-room",
                "GrabBike từ sân bay được; ban đêm dùng vị trí chủ nhà ghim trong hẻm An Thượng, sau các quán cà phê.",
            "non-nuoc-stone-studio",
                "Grab khu \"Ngũ Hành Sơn\" — đường ven biển từ trung tâm có thể mất thêm thời gian.");
    }

    private static Map<String, ViTriple> packageVi() {
        Map<String, ViTriple> map = new HashMap<>();
        map.put(
            "halong-lagoon-escape",
            new ViTriple(
                "Nghỉ vịnh Hạ Long",
                "Bờ biển phía Bắc & Đà Nẵng",
                "Năm ngày giữa mây đá vôi và loft biển Đà Nẵng — kayak, một đêm trên vịnh, tối thong thả Mỹ Khê."));
        map.put(
            "central-heritage-lanterns",
            new ViTriple(
                "Di sản & đèn lồng miền Trung",
                "Hội An · Huế · Đà Nẵng",
                "Bốn ngày phố cổ và kinh thành, căn trung tâm Hải Châu làm nhà tại Đà Nẵng."));
        map.put(
            "son-tra-slow-ridge",
            new ViTriple(
                "Ngày chậm Sơn Trà",
                "Bán đảo Sơn Trà",
                "Bốn ngày gần Sơn Trà — hoàng hôn biển, điểm ngắm bán đảo và nhà vườn có hồ bơi cho buổi tối gia đình."));
        return Map.copyOf(map);
    }
}