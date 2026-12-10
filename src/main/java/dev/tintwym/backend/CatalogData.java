package dev.tintwym.backend;

import java.util.List;
import java.util.Map;

final class CatalogData {
    private CatalogData() {}

    static List<Tour> tours() {
        return List.of(
            new Tour(
                "ha-long-sapa-loop",
                new LocalizedString("Ha Long & Sapa loop", "ဟာလောင်နှင့် ဆာပါ လှည့်ပတ်ခရီး"),
                new LocalizedString("Northern Vietnam", "မြောက်ပိုင်း ဗီယက်နမ်"),
                new LocalizedString(
                    "Bay kayaking, overnight junk boat, then mountain villages and terrace walks.",
                    "ပင်လယ်ကွေ့ ကယပ်စီး၊ တစ်ညတာ လှေကြီးပေါ်အိပ်၊ ထို့နောက် တောင်ရွာများနှင့် လယ်ကွင်းလမ်းလျှောက်။"
                ),
                5,
                780,
                "/images/ha-long.jpg",
                new LocalizedString("Limestone islets rising from Ha Long Bay mist", "ဟာလောင်ပင်လယ်ကွေ့မှ ထုံးကျောက်ကျွန်းငယ်များ"),
                List.of(
                    new LocalizedString("Private transfers Hanoi ↔ Ha Long ↔ Sapa", "ဟနွိုင်း ↔ ဟာလောင် ↔ ဆာပါ ကိုယ်ပိုင်ယာဉ်များ"),
                    new LocalizedString("1 night junk boat with meals", "အစားအသောက်ပါ တစ်ညတာ လှေကြီး"),
                    new LocalizedString("Local mountain guide (2 days)", "တောင်ဒေသ လမ်းညွှန် (၂ ရက်)"),
                    new LocalizedString("Homestay dinner in Ta Van", "တာဗန်ရှိ နေအိမ်ညစာ")
                ),
                List.of(
                    new TourDay(1, new LocalizedString("Hanoi to Ha Long", "ဟနွိုင်းမှ ဟာလောင်"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Depart Hanoi", "ဟနွိုင်းမှ ထွက်ခွာ"), new LocalizedString("Hotel pickup, coastal highway, pier check-in.", "ဟိုတယ်မှ ခေါ်ယူ၊ ကမ်းရိုးတန်းလမ်း၊ ဆိပ်ကမ်းတွင် မှတ်ပုံတင်။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Bay cruise & kayak", "ပင်လယ်ကွေ့ စီးခြင်းနှင့် ကယပ်"), new LocalizedString("Quiet lagoons between karst towers.", "ကျောက်တောင်များကြား အေးငြိမ်းသော ရေအိုင်များ။")),
                        new ItineraryBlock("evening", new LocalizedString("Dinner on deck", "လှေပေါ်ညစာ"), new LocalizedString("Fresh seafood, night sky over the bay.", "ပင်လယ်စာလတ်ဆတ်၊ ပင်လယ်ကွေ့အထက် ညကောင်းကင်။"))
                    )),
                    new TourDay(2, new LocalizedString("Bay morning → Sapa road", "ပင်လယ်ကွေ့နံနက် → ဆာပါလမ်း"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Tai Chi & brunch", "တိုင်ချီနှင့် နံနက်စာ"), new LocalizedString("Light stretch on deck, then sail toward the pier.", "လှေပေါ် လေ့ကျင့်ခန်းပေါ့ပေါ့၊ ထို့နောက် ဆိပ်ကမ်းသို့။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Transfer toward Sapa", "ဆာပါဘက်သို့ ခရီး"), new LocalizedString("Scenic drive into the Hoàng Liên mountains.", "ဟွမ်လျန်တောင်တန်းသို့ ရှုခင်းလမ်း။")),
                        new ItineraryBlock("evening", new LocalizedString("Sapa town arrival", "ဆာပါမြို့ ရောက်ရှိ"), new LocalizedString("Settle in, short walk to the church square.", "တည်းခိုပြီး ဘုရားရှိခိုးကျောင်းရင်ပြင်သို့ လမ်းတိုလျှောက်။"))
                    )),
                    new TourDay(3, new LocalizedString("Terrace villages", "လယ်ကွင်းတောင်ရွာများ"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Ta Van walk", "တာဗန်လမ်းလျှောက်"), new LocalizedString("Guide-led hike through rice terraces and Red Dao villages.", "လမ်းညွှန်နှင့်အတူ လယ်ကွင်းနှင့် ရက်ဒါဝ ရွာများကို လျှောက်လှည့်။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Homestay lunch", "နေအိမ်နေ့လည်စာ"), new LocalizedString("Family table with mountain herbs and smoked pork.", "တောင်ဟင်းအမွေးနှင့် ဝက်အရိုက် ပါသည့် မိသားစုစားပွဲ။")),
                        new ItineraryBlock("evening", new LocalizedString("Quiet mountain night", "တောင်ညတိတ်"), new LocalizedString("Early night for tomorrow’s road back toward the coast.", "မနက်ဖြန် ကမ်းရိုးတန်းသို့ ပြန်ခရီးအတွက် စောစေး အိပ်။"))
                    )),
                    new TourDay(4, new LocalizedString("Fansipan views", "ဖန်ဆီပန်မျှော်ကြည့်"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Cable car or valley drive", "ကြည်ခွင် သို့မဟုတ် ချစ်ကြိုး"), new LocalizedString("Weather-dependent option for panorama or Cat Cat village loop.", "ရာသီလိုက် ရှုခင်း သို့မဟုတ် ကတ်ကတ်ရွာ လှည့်ပတ်။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Descent toward coast", "ကမ်းသို့ ဆင်းခရီး"), new LocalizedString("Long scenic drive with stops for coffee and photos.", "ကော်ဖီနှင့် ဓာတ်ပုံရပ်နားမှု ပါသည့် ရှုခင်းလမ်း။")),
                        new ItineraryBlock("evening", new LocalizedString("Overnight in transit town", "ခရီးကြား တည်းခို"), new LocalizedString("Rest stop overnight before Da Nang homestay handoff.", "ဒါနန်းနေအိမ်သို့ မပြောင်းမီ ခရီးကြား တစ်ည အိပ်။"))
                    )),
                    new TourDay(5, new LocalizedString("Da Nang arrival", "ဒါနန်းရောက်ရှိ"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Final transfer", "နောက်ဆုံးယာဉ်"), new LocalizedString("Continue to Da Nang or airport drop-off.", "ဒါနန်းမြို့ သို့မဟုတ် လေဆိပ်သို့ ဆက်သွားပါ။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Homestay check-in", "နေအိမ် check-in"), new LocalizedString("Beach loft welcome and orientation from your host.", "ကမ်းခြေလော့ဖ် အိမ်ရှင်မှ နှုတ်ဆက်လက်ခံခြင်း။")),
                        new ItineraryBlock("evening", new LocalizedString("My Khe sunset", "မီခေနေဝင်"), new LocalizedString("Unstructured sand walk — trip winds down on your pace.", "သဲသာပြင်လျှောက် — သင့်အချိန်နှင့်အမျှ ခရီးပိတ်ပါ။"))
                    ))
                )
            ),
            new Tour(
                "hoi-an-hue-heritage",
                new LocalizedString("Hoi An & Hue heritage", "ဟွိုင်အန်နှင့် ဟွေ အမွေအနှစ်ခရီး"),
                new LocalizedString("Central coast", "အလယ်ပိုင်း ကမ်းရိုးတန်း"),
                new LocalizedString(
                    "Lantern old town, tailor fittings, imperial citadel, and lagoon cycling.",
                    "မီးပုံးမြို့ဟောင်း၊ အထည်ချုပ်၊ နန်းတော်မြို့ရိုးနှင့် ရေအိုင်ဘေး စက်ဘီးစီး။"
                ),
                4,
                620,
                "/images/hoi-an.jpg",
                new LocalizedString("Lantern-lit street in Hoi An ancient town", "ဟွိုင်အန်မြို့ဟောင်းရှိ မီးပုံးလမ်း"),
                List.of(
                    new LocalizedString("Da Nang airport transfers", "ဒါနန်းလေဆိပ် ယာဉ်ပို့ဆောင်"),
                    new LocalizedString("Private Hue day with driver", "ဟွေ တစ်နေ့တာ ယာဉ်မောင်းပါ"),
                    new LocalizedString("Bike rental in Hoi An", "ဟွိုင်အန် စက်ဘီးငှားရမ်း"),
                    new LocalizedString("Cooking class lunch", "ချက်ပြုတ်သင်တန်းနှင့် နေ့လည်စာ")
                ),
                List.of(
                    new TourDay(1, new LocalizedString("Arrive Hoi An", "ဟွိုင်အန် ရောက်ရှိ"), List.of(
                        new ItineraryBlock("afternoon", new LocalizedString("Old town orientation", "မြို့ဟောင်း လမ်းညွှန်"), new LocalizedString("Thu Bon riverfront, Japanese bridge, cafe stop.", "သူဘွန်မြစ်ကမ်း၊ ဂျပန်တံတား၊ ကော်ဖီဆိုင်ရပ်။")),
                        new ItineraryBlock("evening", new LocalizedString("Lantern hour", "မီးပုံးအချိန်"), new LocalizedString("Walk after dark when shops glow silk and paper.", "ညဘက် ပိုးနှင့် စက္ကူမီးပုံးများ လင်းသောအခါ လမ်းလျှောက်။"))
                    )),
                    new TourDay(2, new LocalizedString("Countryside & kitchen", "ကျေးလက်နှင့် မီးဖိုချောင်"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Bike the lagoon", "ရေအိုင်ဘေး စက်ဘီး"), new LocalizedString("Quiet lanes through Tra Que herb gardens.", "ထရာကွေ့ ဟင်းသီးဟင်းရွက်ဥယျာဉ်များသို့ လမ်းငြိမ်။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Cooking class", "ချက်ပြုတ်သင်တန်း"), new LocalizedString("Market shop, then cook cao lầu and fresh rolls.", "ဈေးဝယ်ပြီး ကောင်လော်နှင့် လတ်ဆတ်လိပ်စားချက်။"))
                    )),
                    new TourDay(3, new LocalizedString("Hue imperial day", "ဟွေနန်းတော်နေ့"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Drive to Hue", "ဟွေသို့ ခရီး"), new LocalizedString("Scenic Hai Van Pass or coastal highway with photo stops.", "ဟိုက်ဗန်လမ်း သို့မဟုတ် ကမ်းရိုးတန်းလမ်းဖြင့် ရှုခင်းရပ်နားမှုများ။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Citadel & mausoleum", "နန်းတော်နှင့် သင်္ချိုင်းဂူ"), new LocalizedString("Guided walk through the Imperial City walls and gardens.", "နန်းတော်မြို့ရိုးနှင့် ဥယျာဉ်များကို လမ်းညွှန်နှင့်လျှောက်လှည့်။")),
                        new ItineraryBlock("evening", new LocalizedString("Perfume River dusk", "သပြေမြစ်နေ့ခင်း"), new LocalizedString("Return toward Hoi An or overnight in Hue old quarter — your driver handles timing.", "ဟွိုင်အန်ပြန်သို့ သို့မဟုတ် ဟွေမြို့ဟောင်း တည်းခို — ယာဉ်မောင်းက အချိန်ညှိပေးသည်။"))
                    )),
                    new TourDay(4, new LocalizedString("Tailor time & slow farewell", "အထည်ချုပ်နှင့် ဖြည်းဖြည်းနှုတ်ဆက်"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Fitting session", "အထည်ချုပ်ဝတ်စုံ"), new LocalizedString("Final tailor measurements or ao dai pickup in old town.", "နောက်ဆုံး ချုပ်ယူမှု သို့မဟုတ် အိုင်ဝတ်စုံ လက်ခံခြင်း။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Thu Bon café afternoon", "သူဘွန်ကော်ဖီနေ့လည်"), new LocalizedString("Unhurried riverside time before Da Nang transfer or departure.", "ဒါနန်းသို့ မပြောင်းမီ မြစ်ကမ်းဘေး အေးဆေးချိန်။")),
                        new ItineraryBlock("evening", new LocalizedString("Handoff to Da Nang", "ဒါနန်းသို့ ပို့ဆောင်"), new LocalizedString("Private transfer to airport or your homestay check-in.", "လေဆိပ် သို့မဟုတ် နေအိမ် check-in သို့ ပြေးတီးပို့ဆောင်။"))
                    ))
                )
            ),
            new Tour(
                "mekong-delta-slow",
                new LocalizedString("Mekong delta slow days", "မဲခေါင်မြစ်ဝ ဖြည်းဖြည်းခရီး"),
                new LocalizedString("Mekong Delta", "မဲခေါင်မြစ်ဝကျွန်းပေါ်"),
                new LocalizedString(
                    "Floating markets at dawn, orchard boats, and a riverside homestay night.",
                    "မိုးသောက် ရေပေါ်ဈေး၊ သစ်သီးခြံလှေများနှင့် မြစ်ကမ်းနေအိမ်တစ်ည။"
                ),
                3,
                340,
                "/images/mekong-boat.jpg",
                new LocalizedString("Ferry and wooden boats on a Mekong Delta river", "မဲခေါင်မြစ်ဝရှိ သင်္ဘောနှင့် သစ်သားလှေများ"),
                List.of(
                    new LocalizedString("Saigon round-trip transfer", "ဆိုင်ဂုံ အသွားအပြန်ယာဉ်"),
                    new LocalizedString("Private sampan morning", "နံနက်ပိုင်း ကိုယ်ပိုင်လှေ"),
                    new LocalizedString("1 night riverside homestay", "မြစ်ကမ်းနေအိမ် တစ်ည"),
                    new LocalizedString("Tropical fruit tasting", "အပူပိုင်းသစ်သီး စမ်းသုံး")
                ),
                List.of(
                    new TourDay(1, new LocalizedString("Saigon to Cai Be", "ဆိုင်ဂုံမှ ကိုင်ဘေ"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Leave the city", "မြို့မှ ထွက်ခွာ"), new LocalizedString("Highway south, canal town arrival before lunch.", "တောင်ဘက်အဝေးပြေးလမ်း၊ နေ့လည်မတိုင်မီ တူးမြောင်းမြို့သို့ ရောက်ရှိ။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Orchard boat", "သစ်သီးခြံလှေ"), new LocalizedString("Drift past coconut and longan gardens.", "အုန်းနှင့် လုံဂန်ဥယျာဉ်များဘေး လှေစီး။")),
                        new ItineraryBlock("evening", new LocalizedString("Homestay supper", "နေအိမ်ညစာ"), new LocalizedString("Family kitchen, hammocks by the water.", "မိသားစုမီးဖိုချောင်၊ ရေဘေး ဟမ်းမော့။"))
                    ))
                )
            )
        );
    }

    static List<Homestay> homestays() {
        LocalizedString daNang = new LocalizedString("Da Nang", "ဒါနန်း");
        return List.of(
            new Homestay(
                "my-khe-beach-loft",
                new LocalizedString("My Khe beach loft", "မီခေ ကမ်းခြေလော့ဖ်"),
                daNang,
                new LocalizedString("My Khe", "မီခေ"),
                new LocalizedString("Bright loft two minutes from the sand — sunrise walks and cafe mornings.", "သဲကမ်းမှ မိနစ်နှစ်မိနစ်သာ — နေထွက်လမ်းလျှောက်နှင့် ကော်ဖီနံနက်များ။"),
                2, 62, 3, 1, 2, 1, "apartment",
                16.0598, 108.2475,
                "/images/stays/my-khe-1.jpg",
                new LocalizedString("Bright beach loft living space near My Khe", "မီခေအနီး ကမ်းခြေလော့ဖ် နေထိုင်ခန်း"),
                List.of("/images/stays/my-khe-1.jpg", "/images/stays/my-khe-2.jpg", "/images/stays/my-khe-3.jpg"),
                4.88, 42,
                List.of(
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi"),
                    new LocalizedString("Beach towels", "ကမ်းခြေပုဝါများ"),
                    new LocalizedString("Self check-in", "ကိုယ်တိုင် ဝင်ရောက်နိုင်")
                ),
                List.of("beach", "wifi", "ac"),
                new LocalizedString("Host Linh leaves fresh fruit and a city map. Quiet after 10pm.", "အိမ်ရှင်လင်းက သစ်သီးလတ်ဆတ်နှင့် မြို့မြေပုံ ထားပေးသည်။ ည ၁၀ နောက် တိတ်ဆိတ်။"),
                gh(
                    "From Da Nang airport (DAD), 15–20 minutes by taxi or Grab along the beach road. Ask the driver for Vo Nguyen Giap / My Khe beach access — the loft is two minutes from the sand.",
                    "ဒါနန်းလေဆိပ် (DAD) မှ ကားဖြင့် ၁၅–၂၀ မိနစ်။ ယာဉ်မောင်းကို Vo Nguyên Giap / မီခေကမ်းခြေ ဖြင့် ဆောင်ရှောက်ခိုင်းပါ — လော့ဖ်သည် သဲထံမှ မိနစ်နှစ်သာ။"
                )
            ),
            new Homestay(
                "hai-chau-courtyard-flat",
                new LocalizedString("Hai Chau courtyard flat", "ဟိုင်ချောင် အတွင်းခြံတိုက်ခန်း"),
                daNang,
                new LocalizedString("Hai Chau", "ဟိုင်ချောင်"),
                new LocalizedString("City-center flat with a leafy courtyard — walk to markets and river cafes.", "မြို့လယ်တိုက်ခန်း၊ စိမ်းလန်းသော အတွင်းခြံ — ဈေးနှင့် မြစ်ကမ်းကော်ဖီဆိုင်များသို့ လမ်းလျှောက်နိုင်။"),
                2, 48, 4, 2, 2, 1, "apartment",
                16.0678, 108.2208,
                "/images/stays/hai-chau-1.jpg",
                new LocalizedString("City courtyard apartment with warm interiors", "နွေးထွေးသော မြို့လယ် အတွင်းခြံတိုက်ခန်း"),
                List.of("/images/stays/hai-chau-1.jpg", "/images/stays/hai-chau-2.jpg", "/images/stays/hai-chau-3.jpg"),
                4.76, 31,
                List.of(
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi"),
                    new LocalizedString("Washer", "အဝတ်လျှော်စက်"),
                    new LocalizedString("Full kitchen", "မီးဖိုချောင် အပြည့်အစုံ")
                ),
                List.of("city-center", "wifi", "ac", "family"),
                new LocalizedString("Hosts An & Hoa can suggest the best bun cha ca nearby.", "အိမ်ရှင်အန်နှင့် ဟွာက အနီးအနား အကောင်းဆုံး ဘွန်းချက်ကာကို ညွှန်ပြပေးနိုင်သည်။"),
                gh(
                    "10 minutes from DAD airport or 5 minutes from Da Nang station. The courtyard is in Hai Chau — pin the Han market area; hosts meet you at the gate if you message arrival time.",
                    "လေဆိပ် ၁၀ မိနစ် သို့မဟုတ် ဘူတာရုံ ၅ မိနစ်။ ဟိုင်ချောင်ရှိ အတွင်းခြံ — ဟန်ဈေး ဧရိယာ pin ထား၍ ရောက်ချိန် ပို့ပေးပါက အိမ်ရှင်များ ဖိတ်ခေါ်ပေးသည်။"
                )
            ),
            new Homestay(
                "son-tra-garden-house",
                new LocalizedString("Son Tra garden house", "ဆွန်ထရာ ဥယျာဉ်အိမ်"),
                daNang,
                new LocalizedString("Son Tra", "ဆွန်ထရာ"),
                new LocalizedString("Quiet hillside house near the peninsula trails — birdsong and sea breeze.", "ကျွန်းဆွယ်လမ်းများအနီး တောင်စောင်းအိမ် — ငှက်သံနှင့် ပင်လယ်လေ။"),
                3, 78, 6, 3, 4, 2, "house",
                16.1162, 108.2784,
                "/images/stays/son-tra-1.jpg",
                new LocalizedString("Hillside garden house with outdoor seating", "ပြင်ပထိုင်ခုံပါ တောင်စောင်း ဥယျာဉ်အိမ်"),
                List.of("/images/stays/son-tra-1.jpg", "/images/stays/son-tra-2.jpg", "/images/stays/son-tra-3.jpg"),
                4.91, 27,
                List.of(
                    new LocalizedString("Private garden", "ကိုယ်ပိုင်ဥယျာဉ်"),
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Parking", "ကားရပ်နားနေရာ"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi")
                ),
                List.of("nature", "family", "wifi", "ac"),
                new LocalizedString("Perfect if you want Son Tra mornings without downtown noise.", "ဆွန်ထရာနံနက်များကို မြို့ဆူညံမှုမပါဘဲ ခံစားချင်သူများအတွက် သင့်တော်သည်။"),
                gh(
                    "20–25 minutes from the city center via the Son Tra peninsula road. A car or scooter works best — the last stretch is hillside. Host can recommend a trusted driver from DAD.",
                    "ဆွန်ထရာကျွန်းဆွယ်လမ်းဖြင့် မြို့လယ်မှ ၂၀–၂၅ မိနစ်။ ကား သို့မဟုတ် စကူတာ အကောင်းဆုံး — နောက်ဆုံးပိုင်း တောင်စောင်း။ လေဆိပ်မှ ယာဉ်မောင်း အကြံပြုနိုင်သည်။"
                )
            ),
            new Homestay(
                "airport-transit-studio",
                new LocalizedString("Airport transit studio", "လေဆိပ် အသွားအပြန် စတူဒီယို"),
                daNang,
                new LocalizedString("Hoa Vang", "ဟွာဗန်း"),
                new LocalizedString("Compact studio near Da Nang airport — ideal for late arrivals and early flights.", "ဒါနန်းလေဆိပ်အနီး ကျစ်လစ်စတူဒီယို — ညဉ့်နက်ရောက်/နံနက်စောထွက်အတွက် သင့်တော်။"),
                1, 35, 2, 1, 1, 1, "apartment",
                16.0439, 108.1990,
                "/images/stays/airport-1.jpg",
                new LocalizedString("Compact modern studio for airport transit nights", "လေဆိပ်အသွားအပြန်အတွက် ကျစ်လစ်ခေတ်မီ စတူဒီယို"),
                List.of("/images/stays/airport-1.jpg", "/images/stays/airport-2.jpg"),
                4.62, 58,
                List.of(
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi"),
                    new LocalizedString("Airport pickup (paid)", "လေဆိပ်ခေါ်ယူ (အခကြေးငွေ)"),
                    new LocalizedString("Self check-in", "ကိုယ်တိုင် ဝင်ရောက်နိုင်")
                ),
                List.of("near-airport", "wifi", "ac"),
                new LocalizedString("Host Minh can arrange a 10-minute airport transfer on request.", "အိမ်ရှင်မင်းက လေဆိပ်ခရီး ၁၀ မိနစ်ကို တောင်းဆိုပါက စီစဉ်ပေးနိုင်သည်။"),
                gh(
                    "Under 10 minutes from Da Nang International Airport — ideal for late arrivals. Message host for paid pickup; otherwise Grab works from the arrival hall.",
                    "ဒါနန်းအပြည်ပြည်ဆိုင်ရ်လေဆိပ်မှ ၁၀ မိနစ်အောက် — ညနက်ရောက်သူများအတွက် သင့်တော်။ အခကြေးငွေဖြင့် လေဆိပ်ခေါ်ယူ တောင်းပါ။ မဟုတ်ရင် Grab သုံး၍ရသည်။"
                )
            ),
            new Homestay(
                "han-river-balcony-apt",
                new LocalizedString("Han River balcony apt", "ဟန်မြစ် လသာဆောင်တိုက်ခန်း"),
                daNang,
                new LocalizedString("Hai Chau", "ဟိုင်ချောင်"),
                new LocalizedString("River-view balcony for dragon bridge nights and evening promenades.", "နဂါးတံတားညများနှင့် ညနေလမ်းလျှောက်အတွက် မြစ်မြင်ကွင်း လသာဆောင်။"),
                2, 70, 3, 1, 2, 1, "apartment",
                16.0712, 108.2249,
                "/images/stays/han-river-1.jpg",
                new LocalizedString("River-view apartment with balcony seating", "လသာဆောင်ပါ မြစ်မြင်ကွင်းတိုက်ခန်း"),
                List.of("/images/stays/han-river-1.jpg", "/images/stays/han-river-2.jpg", "/images/stays/han-river-3.jpg"),
                4.84, 39,
                List.of(
                    new LocalizedString("River view", "မြစ်မြင်ကွင်း"),
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi"),
                    new LocalizedString("Elevator", "ဓာတ်လှေကား")
                ),
                List.of("city-center", "wifi", "ac"),
                new LocalizedString("Ask for the rooftop cafe tip — sunset over the bridge is worth it.", "အမိုးပေါ်ကော်ဖီဆိုင်ကို မေးပါ — တံတားပေါ်နေဝင်ချိန် တန်သည်။"),
                gh(
                    "Central Hai Chau — 10 minutes from the airport, walking distance to Dragon Bridge and the Han River promenade. Drop-off at the building lobby; elevator to the apartment.",
                    "ဟိုင်ချောင်မြို့လယ် — လေဆိပ် ၁၀ မိနစ်၊ နဂါးတံတားနှင့် ဟန်မြစ် လမ်းလျှောက်အကွာအဝေး။ အဆောက်အဦ ဝင်းပေါင်းတွင် ဆင်းပါ။"
                )
            ),
            new Homestay(
                "my-an-family-villa",
                new LocalizedString("My An family villa", "မီအန် မိသားစုဗီလာ"),
                daNang,
                new LocalizedString("My An", "မီအန်"),
                new LocalizedString("Spacious villa for families — pool days and short walk to My An Beach.", "မိသားစုအတွက် ကျယ်ဝန်းဗီလာ — ရေကူးကန်နှင့် မီအန်ကမ်းခြေသို့ လမ်းတို။"),
                3, 145, 8, 4, 5, 3, "house",
                16.0475, 108.2458,
                "/images/stays/my-an-1.jpg",
                new LocalizedString("Family villa with pool and garden lounge", "ရေကူးကန်နှင့် ဥယျာဉ်ပါ မိသားစုဗီလာ"),
                List.of("/images/stays/my-an-1.jpg", "/images/stays/my-an-2.jpg", "/images/stays/my-an-3.jpg"),
                4.93, 21,
                List.of(
                    new LocalizedString("Private pool", "ကိုယ်ပိုင်ရေကူးကန်"),
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi"),
                    new LocalizedString("Parking", "ကားရပ်နားနေရာ"),
                    new LocalizedString("Full kitchen", "မီးဖိုချောင် အပြည့်အစုံ")
                ),
                List.of("beach", "family", "wifi", "ac"),
                new LocalizedString("Host family stocks kids’ beach gear and a high chair on request.", "ကလေးကမ်းခြေပစ္စည်းနှင့် ကလေးထိုင်ခုံကို တောင်းဆိုပါက ပေးသည်။"),
                gh(
                    "My An / beach district: 15 minutes from DAD, 5 minutes on foot to My An Beach. Villa has on-street parking; message gate code before arrival.",
                    "မီအန် / ကမ်းခြေဒေသ — လေဆိပ် ၁၅ မိနစ်၊ မီအန်ကမ်းခြေသို့ ခြေလျင် ၅ မိနစ်။ ကားရပ်နားနိုင်ပြီး ရောက်မည့်အချိန် ပို့ပေးပါ။"
                )
            ),
            new Homestay(
                "an-thuong-cafe-room",
                new LocalizedString("An Thuong cafe room", "အန်ထွောင် ကော်ဖီလမ်းအခန်း"),
                daNang,
                new LocalizedString("My Khe", "မီခေ"),
                new LocalizedString("Private room above a neighborhood cafe street — walk everywhere.", "ရပ်ကွက်ကော်ဖီလမ်းပေါ် ကိုယ်ပိုင်အခန်း — နေရာတိုင်း လမ်းလျှောက်နိုင်။"),
                1, 28, 2, 1, 1, 1, "room",
                16.0541, 108.2442,
                "/images/stays/an-thuong-1.jpg",
                new LocalizedString("Cozy private room above An Thuong cafe streets", "အန်ထွောင်ကော်ဖီလမ်းပေါ် သက်တောင့်သက်သာ အခန်း"),
                List.of("/images/stays/an-thuong-1.jpg", "/images/stays/an-thuong-2.jpg"),
                4.55, 74,
                List.of(
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi"),
                    new LocalizedString("Shared kitchen", "မျှဝေသုံး မီးဖိုချောင်"),
                    new LocalizedString("Cafe downstairs", "အောက်ထပ်ကော်ဖီဆိုင်")
                ),
                List.of("beach", "wifi", "ac"),
                new LocalizedString("Great for solo travelers who want An Thuong energy without a hotel.", "ဟိုတယ်မလိုဘဲ အန်ထွောင် လှုပ်ရှားမှုလိုသော တစ်ဦးတည်းခရီးသည်များအတွက်။"),
                gh(
                    "An Thuong cafe streets off Vo Nguyen Giap — Grab from DAD (~15 min). Evening arrivals: use the host’s pin; scooter parking in the lane behind the cafe.",
                    "Vo Nguyên Giap မှ အန်ထွောင်ကော်ဖီလမ်း — Grab ဖြင့် လေဆိပ် ၁၅ မိနစ်။ ညဘက် ရောက်ပါက host pin သုံးပြီး ကော်ဖီဆိုင်နောက် လမ်းတွင် စကူတာရပ်။"
                )
            ),
            new Homestay(
                "non-nuoc-stone-studio",
                new LocalizedString("Non Nuoc stone studio", "နွန်နွော့ ကျောက်တောင် စတူဒီယို"),
                daNang,
                new LocalizedString("Ngu Hanh Son", "ငူဟန်ဆွန်"),
                new LocalizedString("Calm studio near Marble Mountains — day trips to Hoi An made easy.", "ကျောက်တောင်များအနီး အေးဆေးစတူဒီယို — ဟွိုင်အန်နေ့ခရီး လွယ်ကူ။"),
                2, 44, 3, 1, 2, 1, "apartment",
                15.9991, 108.2635,
                "/images/stays/non-nuoc-1.jpg",
                new LocalizedString("Calm studio near Marble Mountains", "ကျောက်တောင်များအနီး အေးဆေး စတူဒီယို"),
                List.of("/images/stays/non-nuoc-1.jpg", "/images/stays/non-nuoc-2.jpg", "/images/stays/non-nuoc-3.jpg"),
                4.71, 19,
                List.of(
                    new LocalizedString("Air conditioning", "လေအေးပေးစက်"),
                    new LocalizedString("Fast Wi‑Fi", "အမြန် Wi‑Fi"),
                    new LocalizedString("Scooter rental tip", "စကူတာငှားရန် အကြံပြု"),
                    new LocalizedString("Workspace desk", "အလုပ်စားပွဲ")
                ),
                List.of("nature", "wifi", "ac"),
                new LocalizedString("Host Trang shares the quieter trail up Marble Mountains.", "အိမ်ရှင်ထရန်က ကျောက်တောင်များသို့ လူနည်းသော တက်လမ်းကို မျှဝေသည်။"),
                gh(
                    "Marble Mountains (Ngu Hanh Son) area — 25 minutes from DAD, 15 from Hoi An by car. Rent a scooter locally or book a car via host; parking at the studio gate.",
                    "ငူဟန်ဆွန် ကျောက်တောင်ဒေသ — လေဆိပ် ၂၅ မိနစ်၊ ဟွိုင်အန်မှ ကား ၁၅ မိနစ်။ စကူတာ ငှား သို့မဟုတ် ယာဉ်မောင်း စီစဉ်ပါ။"
                )
            )
        );
    }

    static List<TravelPackage> packages() {
        return List.of(
            new TravelPackage(
                "halong-lagoon-escape",
                new LocalizedString("Ha Long lagoon escape", "ဟာလောင်ရေအိုင် ရှောင်လွှဲခရီး"),
                new LocalizedString("North coast & Da Nang base", "မြောက်ကမ်းရိုးတန်း နှင့် ဒါနန်းအခြေစိုက်"),
                new LocalizedString(
                    "Five days between limestone mist and a Da Nang beach loft — bay kayaking, one night on the water, then slow evenings by My Khe.",
                    "ကျောက်တုံးမြူမှုနှင့် ဒါနန်းကမ်းခြေ လော့ဖ်ကြား ငါးရက် — ရေအိုင်ကယပ်၊ ရေပေါ်တစ်ည၊ မီခေညနေများ။"
                ),
                new LocalizedString(
                    "“We wanted Ha Long without rushing back to Hanoi every night.”",
                    "“ဟာနွေးသို့ ညတိုင်း မပြန်ဘဲ ဟာလောင်ကို ခံစားချင်ခဲ့သည်။”"
                ),
                4,
                5,
                1180,
                "/images/ha-long.jpg",
                new LocalizedString("Ha Long Bay karst islands in morning mist", "နံနက်မြူဖြင့် ဟာလောင်ပင်လယ်ကွေ့"),
                List.of(
                    new PackageItem("tour", "ha-long-sapa-loop"),
                    new PackageItem("homestay", "my-khe-beach-loft")
                ),
                List.of(
                    new LocalizedString("Private transfers coordinated as one itinerary", "အစီအစဉ်တစ်ခုလုံး ယာဉ်ပို့ဆောင်"),
                    new LocalizedString("Beach loft before or after the bay loop", "ပင်လယ်ကွေ့ခရီးမတိုင်မီ/ပြီး ကမ်းခြေလော့ဖ်"),
                    new LocalizedString("Single inquiry — no online checkout", "မေးမြန်းမှုတစ်ခုတည်း — အွန်လိုင်း ငွေမချေ")
                )
            ),
            new TravelPackage(
                "central-heritage-lanterns",
                new LocalizedString("Central heritage & lanterns", "အလယ်ပိုင်း အမွေအနှစ်နှင့် မီးပုံးများ"),
                new LocalizedString("Hoi An · Hue · Da Nang", "ဟွိုင်အန် · ဟွေ · ဒါနန်း"),
                new LocalizedString(
                    "Four days of old-town lanterns and imperial citadels, with a Hai Chau courtyard flat as your Da Nang home base.",
                    "ဟိုင်အန်မီးပုံးများနှင့် ဟွေနန်းတော် လေးရက်၊ ဒါနန်းအခြေစိုက် ဟိုင်ချောင်အတွင်းခြံတိုက်ခန်း။"
                ),
                new LocalizedString(
                    "“Tailor a ao dai in the morning, cycle the lagoon by afternoon.”",
                    "“မနက်ပိုင်း အင်္ကျီချုပ်၊ နေ့လည်ပိုင်း ရေအိုင်ဘေး စက်ဘီး။”"
                ),
                3,
                4,
                890,
                "/images/hoi-an.jpg",
                new LocalizedString("Lanterns along a Hoi An canal at dusk", "နေဝင်ချိန် ဟွိုင်အန် တူးမြောင်မီးပုံးများ"),
                List.of(
                    new PackageItem("tour", "hoi-an-hue-heritage"),
                    new PackageItem("homestay", "hai-chau-courtyard-flat")
                ),
                List.of(
                    new LocalizedString("Heritage tour with driver days built in", "ယာဉ်မောင်းပါ အမွေအနှစ်ခရီး"),
                    new LocalizedString("Walkable Da Nang flat between tour legs", "ခရီးအပိုင်းကြား လမ်းလျှောက်နိုင် တိုက်ခန်း"),
                    new LocalizedString("Cooking class lunch included on tour", "ခရီးစဉ်တွင် ချက်ပြုတ်သင်တန်း နေ့လည်စာ")
                )
            ),
            new TravelPackage(
                "son-tra-slow-ridge",
                new LocalizedString("Son Tra slow ridge", "ဆွန်ထရာ ဖြည်းဖြည်းတောင်စောင်း"),
                new LocalizedString("Da Nang peninsula", "ဒါနန်းကျွန်းဆွယ်"),
                new LocalizedString(
                    "Four slow days on Son Tra peninsula — forest viewpoints, beach sunsets, and a hillside garden house with family suppers.",
                    "ဆွန်ထရာကျွန်းဆွယ်တွင် ဖြည်းဖြည်းလေး လေးရက် — တောရှုခင်း၊ ကမ်းနေဝင်၊ မိသားစုညစာပါ တောင်စောင်း ဥယျာဉ်အိမ်။"
                ),
                new LocalizedString(
                    "“Trade one busy city night for langurs at dawn.”",
                    "“မြို့လယ်ညတစ်ပါးကို နံနက်မိုးလင်းရာ မျောက်များနှင့် လဲလဲမယ်။”"
                ),
                3,
                4,
                620,
                "/images/stays/son-tra-1.jpg",
                new LocalizedString("Garden house on the Son Tra hillside", "ဆွန်ထရာတောင်စောင်းရှိ ဥယျာဉ်အိမ်"),
                List.of(
                    new PackageItem("homestay", "son-tra-garden-house")
                ),
                List.of(
                    new LocalizedString("Private garden house — not a city hotel", "ကိုယ်ပိုင်ဥယျာဉ်အိမ် — မြို့ဟိုတယ်မဟုတ်"),
                    new LocalizedString("Peninsula driving tips and quiet lanes mapped by host", "ယာဉ်မောင်း အကြံပြုချက်နှင့် တိတ်ဆိတ်လမ်း မျက်မြင်ပုံ"),
                    new LocalizedString("Optional add-on tours from Da Nang on request", "တောင်းဆိုပါက ဒါနန်းမှ ချိတ်ဆက်ခရီးများ")
                )
            )
        );
    }

    private static LocalizedString gh(String en, String my) {
        return new LocalizedString(en, my);
    }

    private static final Map<String, List<Review>> REVIEWS = Map.of(
        "my-khe-beach-loft", List.of(
            review("Thandar", "Myanmar", "2026-10", 5, "Two minutes to the beach, spotless, and Linh replied fast on Telegram.", "ကမ်းခြေနှင့် နှစ်မိနစ်သာ၊ အလွန်သန့်ရှင်းပြီး လင်းက Telegram မှာ မြန်မြန်ပြန်ဖြေပေးတယ်။"),
            review("Daniel", "Australia", "2026-09", 5, "Sunrise walks every morning. Wi‑Fi was strong enough for video calls.", "နံနက်တိုင်း နေထွက်ချိန် လမ်းလျှောက်ဖြစ်တယ်။ Wi‑Fi က video call အတွက် လုံလောက်တယ်။"),
            review("Mai", "Vietnam", "2026-08", 4, "Bright and comfy. Street can be busy on weekends.", "လင်းပြီး သက်တောင့်သက်သာရှိတယ်။ စနေ၊ တနင်္ဂနွေ လမ်းမှာ လူများတတ်တယ်။")
        ),
        "hai-chau-courtyard-flat", List.of(
            review("Ko Zaw", "Myanmar", "2026-10", 5, "Walkable to Han market and the river. Kitchen had everything we needed.", "ဟန်ဈေးနှင့် မြစ်ကမ်းကို လမ်းလျှောက်သွားလို့ရတယ်။ မီးဖိုချောင်မှာ လိုသမျှ ရှိတယ်။"),
            review("Sophie", "France", "2026-09", 5, "The courtyard is lovely in the evening. Hosts gave great food tips.", "ညနေဘက် အတွင်းခြံက လှတယ်။ အိမ်ရှင်တွေက အစားအသောက် အကြံကောင်းတွေ ပေးတယ်။"),
            review("Kenji", "Japan", "2026-07", 4, "Great location, a little street noise in the morning.", "တည်နေရာကောင်းတယ်၊ မနက်ပိုင်း လမ်းသံ အနည်းငယ် ရှိတယ်။")
        ),
        "son-tra-garden-house", List.of(
            review("Hnin", "Myanmar", "2026-10", 5, "Perfect for our family of six — quiet garden and cool mountain air.", "ခြောက်ယောက် မိသားစုအတွက် အကောင်းဆုံး — ဥယျာဉ်တိတ်ဆိတ်ပြီး တောင်လေ အေးတယ်။"),
            review("Liam", "UK", "2026-08", 5, "We saw langurs on the Son Tra road. The house felt like a retreat.", "ဆွန်ထရာလမ်းမှာ မျောက်တွေ တွေ့ခဲ့တယ်။ အိမ်က အနားယူစခန်းလိုပဲ။"),
            review("Hana", "Korea", "2026-06", 5, "Big kitchen, clean rooms, host arranged a driver for us.", "မီးဖိုချောင်ကျယ်၊ အခန်းသန့်၊ အိမ်ရှင်က ယာဉ်မောင်း စီစဉ်ပေးတယ်။")
        ),
        "airport-transit-studio", List.of(
            review("Aung", "Myanmar", "2026-10", 5, "Ten minutes from the airport — ideal for our early flight.", "လေဆိပ်နှင့် ဆယ်မိနစ်သာ — မနက်စောလေယာဉ်အတွက် အဆင်ပြေဆုံး။"),
            review("Priya", "India", "2026-09", 4, "Compact but very clean. Self check-in was easy at midnight.", "ကျဉ်းပေမယ့် အလွန်သန့်တယ်။ ညသန်းခေါင် ကိုယ်တိုင် check-in လွယ်တယ်။"),
            review("Tom", "USA", "2026-07", 4, "Exactly what you need for one night between flights.", "လေယာဉ်ကြား တစ်ညအတွက် လိုအပ်တာ အတိအကျပဲ။")
        ),
        "han-river-balcony-apt", List.of(
            review("May", "Myanmar", "2026-11", 5, "Watched the Dragon Bridge fire show from the balcony!", "ဝရံတာကနေ နဂါးတံတား မီးပြပွဲကို ကြည့်ခဲ့ရတယ်!"),
            review("Lucas", "Germany", "2026-09", 5, "Modern, spotless, and the river view at night is stunning.", "ခေတ်မီ၊ အလွန်သန့်ပြီး ညဘက် မြစ်မြင်ကွင်းက လှတယ်။"),
            review("Anna", "Poland", "2026-08", 4, "Great views. The elevator was slow at busy times.", "မြင်ကွင်းကောင်းတယ်။ လူများချိန် ဓာတ်လှေကား နှေးတယ်။")
        ),
        "my-an-family-villa", List.of(
            review("Kyaw", "Myanmar", "2026-10", 5, "Three generations stayed together comfortably. Pool was a hit with the kids.", "မျိုးဆက်သုံးဆက် အတူ သက်တောင့်သက်သာ တည်းခဲ့တယ်။ ကလေးတွေ ရေကူးကန်ကို သဘောကျတယ်။"),
            review("Emma", "Canada", "2026-08", 5, "Spacious, safe street, five minutes to the beach.", "ကျယ်ဝန်း၊ လမ်းလုံခြုံပြီး ကမ်းခြေနှင့် ငါးမိနစ်။"),
            review("Wei", "Singapore", "2026-07", 5, "Host stocked breakfast for our first morning. Thoughtful touch.", "ပထမနေ့ မနက်စာအတွက် အိမ်ရှင်က ပြင်ဆင်ထားပေးတယ်။ စေတနာပါတယ်။")
        ),
        "an-thuong-cafe-room", List.of(
            review("Su", "Myanmar", "2026-11", 5, "Budget-friendly and surrounded by cafes. Great for solo trips.", "ဈေးသက်သာပြီး ကော်ဖီဆိုင်တွေ ဝိုင်းနေတယ်။ တစ်ယောက်တည်းခရီးအတွက် ကောင်းတယ်။"),
            review("Jake", "New Zealand", "2026-09", 4, "Lively area at night — bring earplugs if you sleep early.", "ညဘက် စည်ကားတယ် — စောစောအိပ်ရင် နားကြပ် ယူလာပါ။"),
            review("Lina", "Thailand", "2026-08", 4, "Simple room, friendly host, close to My Khe.", "ရိုးရှင်းတဲ့အခန်း၊ ဖော်ရွေတဲ့ အိမ်ရှင်၊ မီခေနှင့် နီးတယ်။")
        ),
        "non-nuoc-stone-studio", List.of(
            review("Nilar", "Myanmar", "2026-10", 5, "Quiet studio near Marble Mountains. The trail tip was gold.", "ကျောက်တောင်အနီး တိတ်ဆိတ်တဲ့ စတူဒီယို။ တောင်တက်လမ်း အကြံက အရမ်းကောင်းတယ်။"),
            review("Marco", "Italy", "2026-08", 5, "Good desk for remote work and a calm beach nearby.", "အဝေးကနေ အလုပ်လုပ်ဖို့ စားပွဲကောင်းပြီး အနီးမှာ ကမ်းခြေ အေးဆေးတယ်။"),
            review("Yuki", "Japan", "2026-06", 4, "Far from the center, but a scooter makes it easy.", "မြို့လယ်နှင့် ဝေးပေမယ့် စကူတာနဲ့ဆို လွယ်တယ်။")
        )
    );

    static Map<String, List<Review>> reviews() {
        return REVIEWS;
    }

    private static Review review(String name, String country, String date, int rating, String en, String my) {
        return new Review(name, country, date, rating, new LocalizedString(en, my), "sample");
    }
}
