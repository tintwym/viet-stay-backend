package dev.tintwym.backend;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fills missing Vietnamese on catalog detail fields, sample reviews, and travel alerts. */
final class CatalogViDetails {
    private CatalogViDetails() {}

    private static final Map<String, String> VI = build();

    static LocalizedString fill(LocalizedString base) {
        if (base == null) {
            return null;
        }
        if (base.vi() != null && !base.vi().isBlank()) {
            return base;
        }
        String vi = VI.get(base.en());
        if (vi == null || vi.isBlank()) {
            return base;
        }
        return new LocalizedString(base.en(), base.my(), vi);
    }

    static List<LocalizedString> fillAll(List<LocalizedString> items) {
        if (items == null) {
            return null;
        }
        return items.stream().map(CatalogViDetails::fill).toList();
    }

    static List<TourDay> fillDays(List<TourDay> days) {
        if (days == null) {
            return null;
        }
        return days.stream()
            .map(day -> new TourDay(
                day.day(),
                fill(day.title()),
                day.blocks() == null
                    ? null
                    : day.blocks().stream()
                        .map(block -> new ItineraryBlock(block.part(), fill(block.title()), fill(block.detail())))
                        .toList()
            ))
            .toList();
    }

    static List<TripPlanDay> fillTripDays(List<TripPlanDay> days) {
        if (days == null) {
            return null;
        }
        return days.stream()
            .map(day -> new TripPlanDay(
                day.day(),
                fill(day.title()),
                day.blocks() == null
                    ? null
                    : day.blocks().stream()
                        .map(block -> new ItineraryBlock(block.part(), fill(block.title()), fill(block.detail())))
                        .toList(),
                day.suggestedTourSlug(),
                day.suggestedHomestaySlug()
            ))
            .toList();
    }

    static Review fillReview(Review review) {
        if (review == null) {
            return null;
        }
        return new Review(
            review.name(),
            review.country(),
            review.date(),
            review.rating(),
            fill(review.text()),
            review.source()
        );
    }

    static AppAlert fillAlert(AppAlert alert) {
        if (alert == null) {
            return null;
        }
        return new AppAlert(
            alert.id(),
            alert.kind(),
            fill(alert.title()),
            fill(alert.body()),
            alert.startDate(),
            alert.endDate(),
            alert.severity(),
            alert.enabled()
        );
    }

    private static Map<String, String> build() {
        Map<String, String> map = new HashMap<>();

        map.put("Sapa rice terraces on the Ha Long & Sapa loop", "Ruộng bậc thang Sa Pa trên hành trình Hạ Long & Sa Pa");
        map.put("Private transfers Hanoi ↔ Ha Long ↔ Sapa", "Xe riêng Hà Nội ↔ Hạ Long ↔ Sa Pa");
        map.put("1 night junk boat with meals", "1 đêm thuyền gỗ, có bữa ăn");
        map.put("Local mountain guide (2 days)", "Hướng dẫn viên núi địa phương (2 ngày)");
        map.put("Homestay dinner in Ta Van", "Bữa tối homestay ở Tả Van");
        map.put("Hanoi to Ha Long", "Hà Nội đi Hạ Long");
        map.put("Depart Hanoi", "Rời Hà Nội");
        map.put("Hotel pickup, coastal highway, pier check-in.", "Đón tại khách sạn, đi đường ven biển, làm thủ tục tại bến.");
        map.put("Bay cruise & kayak", "Du thuyền vịnh & chèo kayak");
        map.put("Quiet lagoons between karst towers.", "Những vụng yên giữa các khối đá vôi.");
        map.put("Dinner on deck", "Ăn tối trên boong");
        map.put("Fresh seafood, night sky over the bay.", "Hải sản tươi, bầu trời đêm trên vịnh.");
        map.put("Bay morning → Sapa road", "Sáng trên vịnh → đường lên Sa Pa");
        map.put("Tai Chi & brunch", "Thái cực & bữa sáng muộn");
        map.put("Light stretch on deck, then sail toward the pier.", "Giãn cơ nhẹ trên boong, rồi thuyền về bến.");
        map.put("Transfer toward Sapa", "Di chuyển lên Sa Pa");
        map.put("Scenic drive into the Hoàng Liên mountains.", "Đường đẹp vào dãy Hoàng Liên.");
        map.put("Sapa town arrival", "Đến thị trấn Sa Pa");
        map.put("Settle in, short walk to the church square.", "Nhận phòng, đi bộ ngắn ra quảng trường nhà thờ.");
        map.put("Terrace villages", "Bản ruộng bậc thang");
        map.put("Ta Van walk", "Đi bộ Tả Van");
        map.put("Guide-led hike through rice terraces and Red Dao villages.", "Hướng dẫn viên đưa đi qua ruộng bậc thang và bản người Dao đỏ.");
        map.put("Homestay lunch", "Ăn trưa homestay");
        map.put("Family table with mountain herbs and smoked pork.", "Bữa cơm nhà với rau rừng và thịt lợn hun khói.");
        map.put("Quiet mountain night", "Đêm núi yên");
        map.put("Early night for tomorrow’s road back toward the coast.", "Nghỉ sớm để mai đi đường về phía biển.");
        map.put("Fansipan views", "Ngắm Fansipan");
        map.put("Cable car or valley drive", "Cáp treo hoặc đi thung lũng");
        map.put("Weather-dependent option for panorama or Cat Cat village loop.", "Tùy thời tiết: ngắm toàn cảnh hoặc vòng bản Cát Cát.");
        map.put("Descent toward coast", "Xuống về phía biển");
        map.put("Long scenic drive with stops for coffee and photos.", "Đường dài, cảnh đẹp, dừng uống cà phê và chụp ảnh.");
        map.put("Overnight in transit town", "Nghỉ đêm ở thị trấn trên đường");
        map.put("Rest stop overnight before Da Nang homestay handoff.", "Nghỉ đêm trước khi nhận homestay Đà Nẵng.");
        map.put("Da Nang arrival", "Đến Đà Nẵng");
        map.put("Final transfer", "Chặng cuối");
        map.put("Continue to Da Nang or airport drop-off.", "Tiếp tục về Đà Nẵng hoặc trả khách tại sân bay.");
        map.put("Homestay check-in", "Nhận phòng homestay");
        map.put("Beach loft welcome and orientation from your host.", "Chủ nhà đón tại loft biển và hướng dẫn khu vực.");
        map.put("My Khe sunset", "Hoàng hôn Mỹ Khê");
        map.put("Unstructured sand walk — trip winds down on your pace.", "Đi bộ trên cát, không lịch cứng — chuyến đi khép lại theo nhịp của bạn.");

        map.put("Lantern-lit street in Hoi An ancient town", "Phố đèn lồng trong phố cổ Hội An");
        map.put("Da Nang airport transfers", "Đưa đón sân bay Đà Nẵng");
        map.put("Private Hue day with driver", "Ngày riêng ở Huế, có tài xế");
        map.put("Bike rental in Hoi An", "Thuê xe đạp ở Hội An");
        map.put("Cooking class lunch", "Bữa trưa lớp nấu ăn");
        map.put("Arrive Hoi An", "Đến Hội An");
        map.put("Old town orientation", "Làm quen phố cổ");
        map.put("Thu Bon riverfront, Japanese bridge, cafe stop.", "Bờ sông Thu Bồn, Chùa Cầu, dừng quán cà phê.");
        map.put("Lantern hour", "Giờ đèn lồng");
        map.put("Walk after dark when shops glow silk and paper.", "Đi bộ khi trời tối, cửa hàng lung linh lụa và đèn giấy.");
        map.put("Countryside & kitchen", "Làng quê & bếp");
        map.put("Bike the lagoon", "Đạp xe quanh đầm");
        map.put("Quiet lanes through Tra Que herb gardens.", "Đường yên qua vườn rau Trà Quế.");
        map.put("Cooking class", "Lớp nấu ăn");
        map.put("Market shop, then cook cao lầu and fresh rolls.", "Đi chợ, rồi nấu cao lầu và cuốn tươi.");
        map.put("Hue imperial day", "Một ngày cố đô Huế");
        map.put("Drive to Hue", "Đi Huế");
        map.put("Scenic Hai Van Pass or coastal highway with photo stops.", "Đèo Hải Vân hoặc đường ven biển, có điểm dừng chụp ảnh.");
        map.put("Citadel & mausoleum", "Kinh thành & lăng");
        map.put("Guided walk through the Imperial City walls and gardens.", "Đi bộ có hướng dẫn trong tường thành và vườn Đại Nội.");
        map.put("Perfume River dusk", "Chiều sông Hương");
        map.put("Return toward Hoi An or overnight in Hue old quarter — your driver handles timing.", "Về Hội An hoặc nghỉ đêm phố cổ Huế — tài xế lo giờ giấc.");
        map.put("Tailor time & slow farewell", "May đo & chia tay thong thả");
        map.put("Fitting session", "Thử đồ");
        map.put("Final tailor measurements or ao dai pickup in old town.", "Đo may lần cuối hoặc nhận áo dài ở phố cổ.");
        map.put("Thu Bon café afternoon", "Chiều cà phê sông Thu Bồn");
        map.put("Unhurried riverside time before Da Nang transfer or departure.", "Ngồi bên sông không vội, trước khi về Đà Nẵng hoặc khởi hành.");
        map.put("Handoff to Da Nang", "Trả khách về Đà Nẵng");
        map.put("Private transfer to airport or your homestay check-in.", "Xe riêng ra sân bay hoặc nhận phòng homestay.");

        map.put("Ferry and wooden boats on a Mekong Delta river", "Phà và thuyền gỗ trên sông miền Tây");
        map.put("Saigon round-trip transfer", "Xe đưa đón khứ hồi Sài Gòn");
        map.put("Private sampan morning", "Một buổi sáng xuồng riêng");
        map.put("1 night riverside homestay", "1 đêm homestay bên sông");
        map.put("Tropical fruit tasting", "Nếm trái cây nhiệt đới");
        map.put("Saigon to Cai Be", "Sài Gòn đi Cái Bè");
        map.put("Leave the city", "Rời thành phố");
        map.put("Highway south, canal town arrival before lunch.", "Đi cao tốc về phía nam, tới thị trấn kênh trước giờ trưa.");
        map.put("Orchard boat", "Thuyền vườn");
        map.put("Drift past coconut and longan gardens.", "Trôi qua vườn dừa và vườn nhãn.");
        map.put("Homestay supper", "Bữa tối homestay");
        map.put("Family kitchen, hammocks by the water.", "Bếp nhà, võng bên mặt nước.");
        map.put("Floating market dawn", "Bình minh chợ nổi");
        map.put("Cai Rang sampan", "Xuồng Cái Răng");
        map.put("Coffee on the water as traders swap fruit and produce.", "Uống cà phê trên sông khi người bán mua bán trái cây và nông sản.");
        map.put("Canal lanes", "Lối kênh");
        map.put("Narrow waterways between palm banks and stilt homes.", "Kênh hẹp giữa bờ dừa và nhà sàn.");
        map.put("Riverside dusk", "Chiều bên sông");
        map.put("Optional cooking help in the homestay kitchen.", "Có thể phụ bếp ở homestay.");
        map.put("Slow return north", "Về phía bắc thong thả");
        map.put("Garden walk & brunch", "Đi vườn & bữa sáng muộn");
        map.put("Papaya, banana, and honey tea before packing.", "Đu đủ, chuối và trà mật ong trước khi xếp đồ.");
        map.put("Road to Saigon", "Đường về Sài Gòn");
        map.put("Scenic delta bridges with a late lunch stop.", "Cầu miền Tây, cảnh đẹp, dừng ăn trưa muộn.");
        map.put("City drop-off", "Trả khách trong thành phố");
        map.put("Hotel or airport transfer in District 1 area.", "Đưa về khách sạn hoặc sân bay khu Quận 1.");

        map.put("My Khe sunrise — Ba Na Hills day trips start from this Da Nang coast", "Bình minh Mỹ Khê — tour Bà Nà Hills trong ngày khởi hành từ bờ biển Đà Nẵng này");
        map.put("Hotel pickup in Da Nang", "Đón tại chỗ ở Đà Nẵng");
        map.put("Ba Na cable car tickets", "Vé cáp treo Bà Nà");
        map.put("English-speaking guide", "Hướng dẫn viên nói tiếng Anh");
        map.put("Lunch on the hill (set menu)", "Ăn trưa trên núi (thực đơn cố định)");
        map.put("Ba Na summit day", "Một ngày trên đỉnh Bà Nà");
        map.put("Cable car up", "Cáp treo lên núi");
        map.put("Sea-to-cloud ride with photo stops over the jungle.", "Đi từ biển lên mây, dừng chụp ảnh trên rừng.");
        map.put("Golden Bridge & village", "Cầu Vàng & làng");
        map.put("Walk the hand-held bridge, then explore the stone village streets.", "Đi trên cầu được nâng bởi đôi bàn tay đá, rồi dạo phố làng đá.");
        map.put("Descent to Da Nang", "Xuống về Đà Nẵng");
        map.put("Return before dusk; optional drop at My Khe for a sand walk.", "Về trước chiều tối; có thể trả khách ở Mỹ Khê để đi bộ trên cát.");

        map.put("Non Nuoc / My Khe coast — Marble Mountains day trips leave from nearby", "Bờ Non Nước / Mỹ Khê — tour Ngũ Hành Sơn trong ngày xuất phát từ gần đó");
        map.put("Da Nang hotel pickup", "Đón tại chỗ ở Đà Nẵng");
        map.put("Ngu Hanh Son entrance fees", "Vé vào Ngũ Hành Sơn");
        map.put("Local guide on the mountain", "Hướng dẫn viên địa phương trên núi");
        map.put("Mineral water & towel", "Nước khoáng & khăn");
        map.put("Mountains & craftsmen", "Núi & thợ đá");
        map.put("Climb & caves", "Leo núi & hang");
        map.put("Steps to Linh Ung pagoda and cool tunnels between peaks.", "Bậc lên chùa Linh Ứng và đường hầm mát giữa các ngọn.");
        map.put("Non Nuoc workshops", "Xưởng Non Nước");
        map.put("Watch marble carving, browse statues and small souvenirs.", "Xem chạm đá, xem tượng và quà nhỏ.");
        map.put("Beach breeze", "Gió biển");
        map.put("Short stop at Non Nuoc sand before return to town.", "Dừng ngắn trên cát Non Nước rồi về phố.");

        map.put("Da Nang bay coast toward the Son Tra peninsula", "Bờ vịnh Đà Nẵng hướng về bán đảo Sơn Trà");
        map.put("Private car & driver", "Xe riêng & tài xế");
        map.put("Peninsula entrance coordination", "Điều phối lối vào bán đảo");
        map.put("Light trail walks with guide", "Đi bộ đường mòn nhẹ với hướng dẫn viên");
        map.put("Packed fruit snack", "Trái cây mang theo");
        map.put("Peninsula loop", "Vòng bán đảo");
        map.put("Ridge road", "Đường sống núi");
        map.put("Wind through monkey forest with stops for photos and fresh air.", "Đi qua rừng khỉ, dừng chụp ảnh và hít thở.");
        map.put("Lady Buddha & bays", "Tượng Phật Bà & các vịnh");
        map.put("Panorama over Da Nang bay, then a quiet cove swim if weather allows.", "Ngắm toàn cảnh vịnh Đà Nẵng, rồi tắm vịnh nhỏ nếu thời tiết cho phép.");
        map.put("Sunset descent", "Xuống núi lúc hoàng hôn");
        map.put("Roll back to your homestay before the city lights switch on.", "Về homestay trước khi đèn phố bật lên.");

        map.put("Central Vietnam coast on the Hai Van Pass & Lang Co day route", "Bờ biển miền Trung trên cung đèo Hải Vân & Lăng Cô");
        map.put("Da Nang pickup & return", "Đón và trả tại Đà Nẵng");
        map.put("Scenic pass stops", "Điểm dừng trên đèo");
        map.put("Lagoon-side lunch", "Ăn trưa bên đầm");
        map.put("Bottled water in vehicle", "Nước đóng chai trên xe");
        map.put("Pass & lagoon coast", "Đèo & bờ đầm");
        map.put("Hai Van ascent", "Lên đèo Hải Vân");
        map.put("Switchbacks with views to Hue and Da Nang bays on clear days.", "Đường cua, ngày trời trong nhìn thấy vịnh Huế và Đà Nẵng.");
        map.put("Lang Co beach time", "Thời gian biển Lăng Cô");
        map.put("Swim or walk the long sandbar between lagoon and sea.", "Tắm hoặc đi bộ trên dải cát dài giữa đầm và biển.");
        map.put("Coastal return", "Về theo đường biển");
        map.put("Drive back via the tunnel or pass — your choice of light.", "Về bằng hầm hoặc đèo — chọn đường theo ánh sáng lúc đó.");

        map.put("Hoi An heritage house on the corridor to My Son sanctuary", "Nhà cổ Hội An trên đường tới thánh địa Mỹ Sơn");
        map.put("Round-trip transfers", "Xe đưa đón khứ hồi");
        map.put("Sanctuary entrance & site guide", "Vé thánh địa & hướng dẫn viên tại chỗ");
        map.put("Cham culture briefing", "Giới thiệu văn hóa Chăm");
        map.put("Bottled water", "Nước đóng chai");
        map.put("Sanctuary morning", "Buổi sáng thánh địa");
        map.put("Valley arrival", "Đến thung lũng");
        map.put("Early start to beat heat; walk the temple groups with your guide.", "Đi sớm tránh nắng; đi các cụm tháp cùng hướng dẫn viên.");
        map.put("Museum & craft stop", "Bảo tàng & điểm thủ công");
        map.put("On-site exhibits, then optional riverside cafe on the return road.", "Xem hiện vật tại chỗ, rồi có thể dừng quán cà phê ven sông trên đường về.");
        map.put("Handoff", "Trả khách");
        map.put("Drop at Da Nang homestay or Hoi An old town — you choose pickup point.", "Trả khách tại homestay Đà Nẵng hoặc phố cổ Hội An — bạn chọn điểm đón.");

        map.put("Clear Da Nang coast water — Cham Islands boats leave from nearby piers", "Nước trong bờ Đà Nẵng — tàu Cù Lao Chàm rời các bến gần đó");
        map.put("Hotel transfer to pier", "Đưa từ chỗ ở ra bến");
        map.put("Round-trip boat & marine park fee", "Tàu khứ hồi & phí khu bảo tồn biển");
        map.put("Snorkel gear rental", "Thuê đồ lặn ống thở");
        map.put("Island lunch", "Ăn trưa trên đảo");
        map.put("Island & reef", "Đảo & rạn");
        map.put("Boat out", "Tàu ra đảo");
        map.put("Briefing on board, then first snorkel over coral gardens.", "Hướng dẫn trên tàu, rồi lặn ống thở lần đầu trên vườn san hô.");
        map.put("Beach & village", "Biển & làng");
        map.put("Swim, dry off, and wander quiet lanes between fishing houses.", "Tắm, lau khô, rồi dạo lối yên giữa nhà dân chài.");
        map.put("Return sail", "Tàu về");
        map.put("Sun on the deck riding back toward Cua Dai pier.", "Nắng trên boong khi tàu về bến Cửa Đại.");

        map.put("Warm lantern light — Da Nang food walks glow like this after dark", "Ánh đèn lồng ấm — tour ẩm thực Đà Nẵng lung linh như vậy khi trời tối");
        map.put("Guided tasting portions (5–7 stops)", "Phần nếm có hướng dẫn (5–7 điểm)");
        map.put("Market walk in Hai Chau", "Đi chợ Hải Châu");
        map.put("Dragon Bridge timing tips", "Mẹo canh giờ Cầu Rồng");
        map.put("Vegetarian alternatives on request", "Có món chay nếu báo trước");
        map.put("Markets to river", "Từ chợ ra sông");
        map.put("Han market loop", "Vòng chợ Hàn");
        map.put("Sample herbs, pickles, and banh trang before the stalls thin out.", "Nếm rau thơm, đồ muối và bánh tráng trước khi sạp vãn.");
        map.put("Riverfront, noodles & night market", "Bờ sông, mì & chợ đêm");
        map.put("Mi quang or bun cha ca by the Han, then che or coconut at the night stalls.", "Mì Quảng hoặc bún chả cá bên sông Hàn, rồi chè hoặc nước dừa ở sạp đêm.");

        map.put("My Khe beach at golden hour — loft is two minutes from this sand", "Biển Mỹ Khê lúc nắng vàng — loft cách bãi cát này hai phút");
        map.put("Air conditioning", "Máy lạnh");
        map.put("Fast Wi‑Fi", "Wi‑Fi nhanh");
        map.put("Beach towels", "Khăn biển");
        map.put("Self check-in", "Tự nhận phòng");
        map.put("Host Linh leaves fresh fruit and a city map. Quiet after 10pm.", "Chủ nhà Linh để sẵn trái cây tươi và bản đồ thành phố. Yên tĩnh sau 22 giờ.");
        map.put(
            "From Da Nang airport (DAD), 15–20 minutes by taxi or Grab along the beach road. Ask the driver for Vo Nguyen Giap / My Khe beach access — the loft is two minutes from the sand.",
            "Từ sân bay Đà Nẵng (DAD), taxi hoặc Grab theo đường biển mất 15–20 phút. Bảo tài xế lối Võ Nguyên Giáp / biển Mỹ Khê — loft cách cát hai phút."
        );
        map.put("Bright city apartment interiors in Hai Chau", "Nội thất căn hộ sáng ở Hải Châu");
        map.put("Washer", "Máy giặt");
        map.put("Full kitchen", "Bếp đầy đủ");
        map.put("Hosts An & Hoa can suggest the best bun cha ca nearby.", "Chủ nhà An và Hoa có thể chỉ quán bún chả cá ngon ở gần.");
        map.put(
            "10 minutes from DAD airport or 5 minutes from Da Nang station. The courtyard is in Hai Chau — pin the Han market area; hosts meet you at the gate if you message arrival time.",
            "Cách sân bay DAD 10 phút hoặc ga Đà Nẵng 5 phút. Sân trong ở Hải Châu — ghim khu chợ Hàn; chủ nhà ra cổng đón nếu bạn nhắn giờ đến."
        );
        map.put("Garden house with pool near the Son Tra peninsula", "Nhà vườn có hồ bơi gần bán đảo Sơn Trà");
        map.put("Private pool", "Hồ bơi riêng");
        map.put("Parking", "Chỗ đậu xe");
        map.put("Perfect if you want Son Tra mornings without downtown noise.", "Hợp nếu bạn muốn buổi sáng Sơn Trà, tránh ồn trung tâm.");
        map.put(
            "20–25 minutes from the city center via the Son Tra peninsula road. A car or scooter works best — the last stretch is hillside. Host can recommend a trusted driver from DAD.",
            "Cách trung tâm 20–25 phút theo đường bán đảo Sơn Trà. Đi ô tô hoặc xe máy là tiện nhất — đoạn cuối là dốc. Chủ nhà có thể giới thiệu tài xế tin cậy từ DAD."
        );
        map.put("Bright modern apartment near the Han River district", "Căn hộ hiện đại, sáng, gần khu sông Hàn");
        map.put("Near Han River", "Gần sông Hàn");
        map.put("Elevator", "Thang máy");
        map.put("Ask for the rooftop cafe tip — sunset over the bridge is worth it.", "Hỏi chủ nhà quán cà phê sân thượng — hoàng hôn trên cầu rất đáng xem.");
        map.put(
            "Central Hai Chau — 10 minutes from the airport, walking distance to Dragon Bridge and the Han River promenade. Drop-off at the building lobby; elevator to the apartment.",
            "Trung tâm Hải Châu — cách sân bay 10 phút, đi bộ tới Cầu Rồng và đường dạo sông Hàn. Xuống ở sảnh tòa nhà; thang máy lên căn hộ."
        );
        map.put("Family villa with pool and garden lounge", "Villa gia đình có hồ bơi và chỗ ngồi vườn");
        map.put("Host family stocks kids’ beach gear and a high chair on request.", "Gia đình chủ nhà chuẩn bị đồ biển cho trẻ và ghế ăn nếu báo trước.");
        map.put(
            "My An / beach district: 15 minutes from DAD, 5 minutes on foot to My An Beach. Villa has on-street parking; message gate code before arrival.",
            "Mỹ An / khu biển: cách DAD 15 phút, đi bộ 5 phút tới biển Mỹ An. Villa đậu xe ngoài đường; nhắn mã cổng trước khi đến."
        );
        map.put("Bright modern studio in the Non Nuoc / Marble Mountains area", "Studio hiện đại, sáng, khu Non Nước / Ngũ Hành Sơn");
        map.put("Scooter rental tip", "Gợi ý thuê xe máy");
        map.put("Workspace desk", "Bàn làm việc");
        map.put("Host Trang shares the quieter trail up Marble Mountains.", "Chủ nhà Trang chỉ lối lên Ngũ Hành Sơn ít người hơn.");
        map.put(
            "Marble Mountains (Ngu Hanh Son) area — 25 minutes from DAD, 15 from Hoi An by car. Rent a scooter locally or book a car via host; parking at the studio gate.",
            "Khu Ngũ Hành Sơn — cách DAD 25 phút, cách Hội An 15 phút bằng ô tô. Thuê xe máy tại chỗ hoặc đặt xe qua chủ nhà; đậu xe ở cổng studio."
        );
        map.put(
            "Message us with your arrival time for transfer tips and a pinned location.",
            "Nhắn giờ đến để chúng tôi gửi mẹo di chuyển và vị trí đã ghim."
        );

        map.put("“We wanted Ha Long without rushing back to Hanoi every night.”", "“Chúng tôi muốn ở Hạ Long mà không phải về Hà Nội mỗi đêm.”");
        map.put("Ha Long Bay karst islands in morning mist", "Đảo đá vôi vịnh Hạ Long trong sương sớm");
        map.put("Private transfers coordinated as one itinerary", "Xe riêng được sắp trong một lịch trình");
        map.put("Beach loft before or after the bay loop", "Loft biển trước hoặc sau vòng vịnh");
        map.put("Single inquiry — no online checkout", "Một yêu cầu — không thanh toán trên trang");
        map.put("“Have an ao dai tailored in the morning, cycle the lagoon by afternoon.”", "“Sáng may áo dài, chiều đạp xe quanh đầm.”");
        map.put("Red lanterns glowing at night in Hoi An", "Đèn lồng đỏ sáng đêm ở Hội An");
        map.put("Heritage tour with driver days built in", "Tour di sản, đã có ngày đi cùng tài xế");
        map.put("Walkable Da Nang flat between tour legs", "Căn hộ Đà Nẵng đi bộ được, nằm giữa các chặng tour");
        map.put("Cooking class lunch included on tour", "Tour đã gồm bữa trưa lớp nấu ăn");
        map.put("“Trade one busy city night for a quiet pool evening.”", "“Đổi một đêm phố đông lấy một tối hồ bơi yên.”");
        map.put("Private garden house with pool — not a city hotel", "Nhà vườn riêng có hồ bơi — không phải khách sạn phố");
        map.put("Peninsula driving tips and quiet lanes mapped by host", "Chủ nhà chỉ đường lái trên bán đảo và các lối yên");
        map.put("Optional add-on tours from Da Nang on request", "Có thể thêm tour từ Đà Nẵng nếu báo trước");

        map.put("Two minutes to the beach, spotless, and Linh replied fast on Telegram.", "Cách biển hai phút, rất sạch, và Linh trả lời Telegram rất nhanh.");
        map.put("Sunrise walks every morning. Wi‑Fi was strong enough for video calls.", "Sáng nào cũng đi bộ lúc bình minh. Wi‑Fi đủ mạnh để gọi video.");
        map.put("Bright and comfy. Street can be busy on weekends.", "Sáng và dễ chịu. Cuối tuần đường có thể đông.");
        map.put("Walkable to Han market and the river. Kitchen had everything we needed.", "Đi bộ tới chợ Hàn và sông. Bếp có đủ đồ chúng tôi cần.");
        map.put("The courtyard is lovely in the evening. Hosts gave great food tips.", "Sân trong rất đẹp buổi tối. Chủ nhà chỉ quán ăn rất hay.");
        map.put("Great location, a little street noise in the morning.", "Vị trí tốt, sáng có chút tiếng đường.");
        map.put("Perfect for our family of six — quiet garden and cool mountain air.", "Hợp gia đình sáu người — vườn yên và không khí núi mát.");
        map.put("We saw langurs on the Son Tra road. The house felt like a retreat.", "Chúng tôi thấy voọc trên đường Sơn Trà. Nhà như một chỗ nghỉ.");
        map.put("Big kitchen, clean rooms, host arranged a driver for us.", "Bếp rộng, phòng sạch, chủ nhà sắp tài xế cho chúng tôi.");
        map.put("Ten minutes from the airport — ideal for our early flight.", "Cách sân bay mười phút — hợp chuyến bay sớm.");
        map.put("Compact but very clean. Self check-in was easy at midnight.", "Nhỏ nhưng rất sạch. Tự nhận phòng lúc nửa đêm vẫn dễ.");
        map.put("Exactly what you need for one night between flights.", "Đúng những gì cần cho một đêm giữa hai chuyến bay.");
        map.put("Watched the Dragon Bridge fire show from the balcony!", "Xem Cầu Rồng phun lửa từ ban công!");
        map.put("Modern, spotless, and the river view at night is stunning.", "Hiện đại, rất sạch, và cảnh sông ban đêm rất đẹp.");
        map.put("Great views. The elevator was slow at busy times.", "Cảnh đẹp. Giờ đông thang máy hơi chậm.");
        map.put("Three generations stayed together comfortably. Pool was a hit with the kids.", "Ba thế hệ ở cùng thoải mái. Trẻ rất thích hồ bơi.");
        map.put("Spacious, safe street, five minutes to the beach.", "Rộng, đường an toàn, năm phút tới biển.");
        map.put("Host stocked breakfast for our first morning. Thoughtful touch.", "Chủ nhà chuẩn bị bữa sáng cho buổi đầu. Chu đáo.");
        map.put("Budget-friendly and surrounded by cafes. Great for solo trips.", "Giá vừa phải, xung quanh nhiều quán cà phê. Hợp đi một mình.");
        map.put("Lively area at night — bring earplugs if you sleep early.", "Ban đêm khu này sôi động — ngủ sớm thì mang nút tai.");
        map.put("Simple room, friendly host, close to My Khe.", "Phòng đơn giản, chủ nhà thân thiện, gần Mỹ Khê.");
        map.put("Quiet studio near Marble Mountains. The trail tip was gold.", "Studio yên gần Ngũ Hành Sơn. Mẹo đường mòn rất quý.");
        map.put("Good desk for remote work and a calm beach nearby.", "Bàn tốt để làm việc từ xa, gần đó có biển yên.");
        map.put("Far from the center, but a scooter makes it easy.", "Xa trung tâm, nhưng có xe máy thì đi lại dễ.");

        map.put("Vietnam New Year’s Day", "Tết Dương lịch");
        map.put("Banks and many offices close. Grab still runs; book stays early if you arrive this week.", "Ngân hàng và nhiều văn phòng nghỉ. Grab vẫn chạy; nếu đến tuần này hãy đặt chỗ ở sớm.");
        map.put("Public holiday. Transport and tourist services still operate; confirm late check-ins with your host.", "Ngày lễ. Xe cộ và dịch vụ du lịch vẫn hoạt động; xác nhận nhận phòng muộn với chủ nhà.");
        map.put("Tết (Lunar New Year) holiday week", "Tuần nghỉ Tết Nguyên đán");
        map.put(
            "Vietnam’s biggest holiday. Intercity transport and popular stays sell out — confirm bookings and expect higher rates. Many family restaurants pause; tourist spots stay open with shorter hours.",
            "Kỳ nghỉ lớn nhất của Việt Nam. Xe liên tỉnh và chỗ ở đông khách thường hết — xác nhận đặt chỗ và chuẩn bị giá cao hơn. Nhiều quán gia đình tạm nghỉ; điểm du lịch vẫn mở, giờ ngắn hơn."
        );
        map.put(
            "Expect sold-out flights and stays around early February. Message us if you need a flexible Da Nang base during Tết.",
            "Đầu tháng 2, vé máy bay và chỗ ở thường hết. Nhắn chúng tôi nếu bạn cần chỗ ở Đà Nẵng linh hoạt trong dịp Tết."
        );
        map.put("Plan ahead for Tết week", "Chuẩn bị trước tuần Tết");
        map.put(
            "If your trip overlaps mid-February, lock in Da Nang stays and day tours now. We can suggest open kitchens and quieter beaches during Tết.",
            "Nếu chuyến đi trùng giữa tháng 2, hãy chốt chỗ ở Đà Nẵng và tour trong ngày ngay. Chúng tôi có thể gợi ý quán còn mở và bãi biển vắng hơn trong dịp Tết."
        );
        map.put("Giỗ Tổ Hùng Vương (Hung Kings)", "Giỗ Tổ Hùng Vương");
        map.put("National holiday — some offices closed. Da Nang beaches and tours usually run as normal.", "Ngày lễ quốc gia — một số văn phòng nghỉ. Biển và tour Đà Nẵng thường vẫn chạy bình thường.");
        map.put("National holiday. Most Da Nang day tours still run; offices may be closed.", "Ngày lễ quốc gia. Phần lớn tour trong ngày ở Đà Nẵng vẫn chạy; văn phòng có thể nghỉ.");
        map.put("Reunification Day & Labor Day long weekend", "Kỳ nghỉ dài 30/4 và 1/5");
        map.put(
            "30 Apr–1 May (and bridging days) are peak domestic travel. Book My Khe / Hoi An day trips early; expect crowded cable cars at Ba Na.",
            "30/4–1/5 (và các ngày nối) là cao điểm khách nội địa. Đặt sớm tour Mỹ Khê / Hội An; cáp treo Bà Nà thường đông."
        );
        map.put(
            "Peak domestic travel again. Reserve stays and Ba Na / Cham Island seats before the weekend rush.",
            "Lại vào cao điểm khách nội địa. Giữ chỗ ở và chỗ Bà Nà / Cù Lao Chàm trước khi cuối tuần đông."
        );
        map.put("Vietnam National Day", "Quốc khánh Việt Nam");
        map.put(
            "Public holiday with city celebrations. Hotels fill fast on the coast — inquire early if you need a Da Nang stay.",
            "Ngày lễ, thành phố có lễ hội. Khách sạn ven biển đầy nhanh — hỏi sớm nếu cần chỗ ở Đà Nẵng."
        );
        map.put("Public holiday. Coastal stays and fireworks nights book up — inquire early.", "Ngày lễ. Chỗ ở ven biển và đêm pháo hoa thường kín — hỏi sớm.");

        map.put("Morning on the route", "Buổi sáng trên hành trình");
        map.put("Main activity", "Hoạt động chính");
        map.put("Dinner", "Ăn tối");
        map.put("Slow breakfast", "Bữa sáng thong thả");
        map.put("Pack calmly and confirm your airport or onward transfer with the host.", "Xếp đồ thong thả và xác nhận xe ra sân bay hoặc chặng tiếp theo với chủ nhà.");
        map.put("Checkout", "Trả phòng");
        map.put("Arrive and settle", "Đến nơi và nghỉ ngơi");
        map.put("Host welcome, room orientation, and a short rest after the journey.", "Chủ nhà đón, hướng dẫn phòng và nghỉ ngắn sau hành trình.");
        map.put("Neighborhood walk", "Đi bộ quanh khu");
        map.put("Market morning", "Buổi sáng đi chợ");
        map.put("Walk to a nearby market or cafe instead of repeating yesterday’s route.", "Đi bộ tới chợ hoặc quán gần đó, không lặp lại lịch hôm trước.");
        map.put("Free local hours", "Giờ tự do tại chỗ");
        map.put("Farewell morning", "Buổi sáng chia tay");
        map.put("Neighborhood day", "Một ngày quanh khu");
        map.put("Enjoy a local breakfast and coffee near where you’re staying.", "Ăn sáng và cà phê gần chỗ ở.");
        map.put("Pack calmly and confirm your airport or onward transfer.", "Xếp đồ thong thả và xác nhận xe ra sân bay hoặc chặng tiếp theo.");
        map.put("Local market", "Chợ địa phương");
        map.put("Browse a neighborhood market and pick up a few souvenirs.", "Dạo chợ quanh khu và mua vài món quà.");
        map.put("Hanoi at your own pace", "Hà Nội theo nhịp của bạn");
        map.put("Ho Chi Minh City at your own pace", "TP.HCM theo nhịp của bạn");
        map.put("Old Quarter walk", "Đi bộ phố cổ");
        map.put("District 1 landmarks", "Điểm nổi bật Quận 1");
        map.put("Wander around Hoan Kiem Lake and the old trading streets.", "Dạo hồ Hoàn Kiếm và các phố buôn bán cũ.");
        map.put("See the Central Post Office, Ben Thanh Market, and nearby cafes.", "Xem Bưu điện Trung tâm, chợ Bến Thành và các quán gần đó.");
        map.put("Temple of Literature", "Văn Miếu");
        map.put("History museum visit", "Tham quan bảo tàng lịch sử");
        map.put("Quiet courtyards at Vietnam’s first university.", "Sân yên tại trường đại học đầu tiên của Việt Nam.");
        map.put("Learn about the city’s past at the War Remnants Museum.", "Tìm hiểu quá khứ thành phố tại Bảo tàng Chứng tích Chiến tranh.");
        map.put("Free time", "Thời gian tự do");

        map.put("Try cao lầu or white rose dumplings near the Japanese Bridge, then a quiet riverfront walk.", "Thử cao lầu hoặc bánh bao bánh vạc gần Chùa Cầu, rồi đi bộ yên bên sông.");
        map.put("Ask the host for a Tra Que herb-garden table, or banh mi from a side-street stall.", "Nhờ chủ nhà chỉ bàn ăn ở vườn rau Trà Quế, hoặc bánh mì ở quán hẻm.");
        map.put("Hue-style bun bo or a citadel-area cafe dinner before an early night.", "Ăn bún bò kiểu Huế hoặc tối ở quán gần Đại Nội, rồi nghỉ sớm.");
        map.put("Share a Hoi An seafood hotpot away from the busiest lantern streets.", "Ăn lẩu hải sản Hội An ở chỗ vắng hơn các phố đèn lồng đông nhất.");
        map.put("Look for mi Quang and a lime soda at a Hai Chau neighborhood stall.", "Tìm mì Quảng và soda chanh ở quán khu Hải Châu.");
        map.put("Book a small riverfront grill and skip the set-menu tourist boats.", "Đặt bàn nướng nhỏ bên sông và bỏ qua thuyền du lịch thực đơn cố định.");
        map.put("Ask for com ga Hoi An and a quieter cafe after the old-town crowds thin.", "Gọi cơm gà Hội An và một quán cà phê yên hơn khi phố cổ vãn khách.");
        map.put("Riverside fruit plate or elephant-ear fish at a homestay table — keep dinner early.", "Ăn đĩa trái cây bên sông hoặc cá tai tượng ở bàn homestay — nên ăn tối sớm.");
        map.put("Try banh xeo and coconut candy from a canal-side kitchen.", "Thử bánh xèo và kẹo dừa từ bếp bên kênh.");
        map.put("Ask for grilled snakehead with rice paper and a lime dip.", "Gọi cá lóc nướng cuốn bánh tráng, chấm nước chanh.");
        map.put("Share a hotpot of local greens and river fish with the host family.", "Ăn lẩu rau địa phương và cá sông cùng gia đình chủ nhà.");
        map.put("Pick a floating-market breakfast of hu tieu and iced coffee.", "Ăn sáng hủ tiếu và cà phê đá ở chợ nổi.");
        map.put("Look for pomelo salad and a quiet riverside dessert stall.", "Tìm gỏi bưởi và quán chè yên bên sông.");
        map.put("Keep the last night simple: grilled fish, herbs, and early rest.", "Đêm cuối giữ đơn giản: cá nướng, rau thơm và nghỉ sớm.");
        map.put("Bay seafood on the junk deck, away from the pier snack stalls.", "Ăn hải sản trên boong thuyền, tránh các quầy ăn vặt ở bến.");
        map.put("Look for grilled squid and a quiet beer after the kayak session.", "Sau khi chèo kayak, tìm mực nướng và một ly bia yên.");
        map.put("In Sapa, try mountain herbs, smoked pork, and a family homestay table.", "Ở Sa Pa, thử rau rừng, thịt lợn hun khói và bữa cơm nhà tại homestay.");
        map.put("Ask for thang co only if you want it — otherwise choose grilled meats and greens.", "Chỉ gọi thắng cố nếu bạn muốn — không thì chọn thịt nướng và rau.");
        map.put("Share a hotpot in Sapa town before the mountain night turns cold.", "Ăn lẩu ở thị trấn Sa Pa trước khi đêm núi trở lạnh.");
        map.put("Pick a roadside cafe lunch on the drive back toward the coast.", "Ăn trưa ở quán ven đường trên lối về phía biển.");
        map.put("Finish with My Khe grilled seafood once you reach Da Nang.", "Khi tới Đà Nẵng, kết thúc bằng hải sản nướng ở Mỹ Khê.");
        map.put("My Khe grilled seafood or mi Quang near Hai Chau — grab early.", "Hải sản nướng Mỹ Khê hoặc mì Quảng gần Hải Châu — nên đi sớm.");
        map.put("Try banh mi and a salt coffee on a quieter An Thuong side street.", "Thử bánh mì và cà phê muối ở một hẻm yên hơn tại An Thượng.");
        map.put("Look for bun cha ca and a Han River evening walk after dinner.", "Ăn bún chả cá, rồi đi bộ bên sông Hàn sau bữa tối.");
        map.put("Ask the host for a Son Tra seafood spot away from the night market.", "Nhờ chủ nhà chỉ quán hải sản Sơn Trà, tránh chợ đêm đông.");
        map.put("Share banh xeo and fresh rolls at a local family kitchen.", "Ăn bánh xèo và cuốn tươi ở bếp gia đình địa phương.");
        map.put("Pick mi Quang ga and a coconut coffee before an early night.", "Chọn mì Quảng gà và cà phê dừa trước khi nghỉ sớm.");
        map.put("Keep the last dinner close to the stay: grilled fish and herbs.", "Bữa tối cuối nên gần chỗ ở: cá nướng và rau thơm.");

        return Map.copyOf(map);
    }
}
