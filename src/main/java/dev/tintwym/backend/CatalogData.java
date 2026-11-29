package dev.tintwym.backend;

import java.util.List;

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
                    "ပင်လယ်ကွေ့ ကယပ်၊ တစ်ညတာ ဘုတ်စီး၊ ထို့နောက် တောင်ရွာများနှင့် လယ်ကွင်းလမ်းလျှောက်။"
                ),
                5,
                780,
                "/images/ha-long.jpg",
                new LocalizedString("Limestone islets rising from Ha Long Bay mist", "ဟာလောင်ပင်လယ်ကွေ့မှ ထုံးကျောက်ကျွန်းငယ်များ"),
                List.of(
                    new LocalizedString("Private transfers Hanoi ↔ Ha Long ↔ Sapa", "ဟနွိုင်း ↔ ဟာလောင် ↔ ဆာပါ ယာဉ်များ"),
                    new LocalizedString("1 night junk boat with meals", "အစားအသောက်ပါ တစ်ညတာ ဘုတ်"),
                    new LocalizedString("Local mountain guide (2 days)", "တောင်ဒေသ လမ်းညွှန် (၂ ရက်)"),
                    new LocalizedString("Homestay dinner in Ta Van", "တာဗန်ရှိ နေအိမ်ညစာ")
                ),
                List.of(
                    new TourDay(1, new LocalizedString("Hanoi to Ha Long", "ဟနွိုင်းမှ ဟာလောင်"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Depart Hanoi", "ဟနွိုင်းမှ ထွက်ခွာ"), new LocalizedString("Hotel pickup, coastal highway, pier check-in.", "ဟိုတယ်မှ ခေါ်ယူ၊ ကမ်းရိုးတန်းလမ်း၊ ဆိပ်ကမ်း check-in။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Bay cruise & kayak", "ပင်လယ်ကွေ့ စီးခြင်းနှင့် ကယပ်"), new LocalizedString("Quiet lagoons between karst towers.", "ကျောက်တောင်များကြား အေးငြိမ်းသော ရေအိုင်များ။")),
                        new ItineraryBlock("evening", new LocalizedString("Dinner on deck", "ဘုတ်ပေါ်ညစာ"), new LocalizedString("Fresh seafood, night sky over the bay.", "ပင်လယ်စာလတ်ဆတ်၊ ပင်လယ်ကွေ့အထက် ညကောင်းကင်။"))
                    )),
                    new TourDay(2, new LocalizedString("Bay morning → Sapa road", "ပင်လယ်ကွေ့နံနက် → ဆာပါလမ်း"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Tai Chi & brunch", "တိုင်ချီနှင့် နံနက်စာ"), new LocalizedString("Light stretch on deck, then sail toward the pier.", "ဘုတ်ပေါ် လေ့ကျင့်ခန်းပေါ့ပေါ့၊ ထို့နောက် ဆိပ်ကမ်းသို့။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Transfer toward Sapa", "ဆာပါဘက်သို့ ခရီး"), new LocalizedString("Scenic drive into the Hoàng Liên mountains.", "ဟွမ်လျန်တောင်တန်းသို့ ရှုခင်းလမ်း။")),
                        new ItineraryBlock("evening", new LocalizedString("Sapa town arrival", "ဆာပါမြို့ ရောက်ရှိ"), new LocalizedString("Settle in, short walk to the church square.", "တည်းခို၊ ဘုရားကျောင်းရင်ပြင်သို့ လမ်းတို။"))
                    ))
                )
            ),
            new Tour(
                "hoi-an-hue-heritage",
                new LocalizedString("Hoi An & Hue heritage", "ဟွိုင်အန်နှင့် ဟွေ အမွေအနှစ်ခရီး"),
                new LocalizedString("Central coast", "အလယ်ပိုင်း ကမ်းရိုးတန်း"),
                new LocalizedString(
                    "Lantern old town, tailor fittings, imperial citadel, and lagoon cycling.",
                    "မီးပုံးမြို့ဟောင်း၊ အထည်ချုပ်၊ နန်းတော်မြို့ရိုးနှင့် ရေအိုင်စက်ဘီး။"
                ),
                4,
                620,
                "/images/hoi-an.jpg",
                new LocalizedString("Lantern-lit street in Hoi An ancient town", "ဟွိုင်အန်မြို့ဟောင်းရှိ မီးပုံးလမ်း"),
                List.of(
                    new LocalizedString("Da Nang airport transfers", "ဒါနန်းလေဆိပ် ယာဉ်"),
                    new LocalizedString("Private Hue day with driver", "ဟွေ တစ်နေ့တာ ယာဉ်မောင်းပါ"),
                    new LocalizedString("Bike rental in Hoi An", "ဟွိုင်အန် စက်ဘီးငှား"),
                    new LocalizedString("Cooking class lunch", "ချက်ပြုတ်သင်တန်းနေ့လည်စာ")
                ),
                List.of(
                    new TourDay(1, new LocalizedString("Arrive Hoi An", "ဟွိုင်အန် ရောက်ရှိ"), List.of(
                        new ItineraryBlock("afternoon", new LocalizedString("Old town orientation", "မြို့ဟောင်း လမ်းညွှန်"), new LocalizedString("Thu Bon riverfront, Japanese bridge, cafe stop.", "သူဘွန်မြစ်ကမ်း၊ ဂျပန်တံတား၊ ကော်ဖီရပ်။")),
                        new ItineraryBlock("evening", new LocalizedString("Lantern hour", "မီးပုံးအချိန်"), new LocalizedString("Walk after dark when shops glow silk and paper.", "ညဘက် ပိုးနှင့် စက္ကူမီးပုံးများ လင်းသောအခါ လမ်းလျှောက်။"))
                    )),
                    new TourDay(2, new LocalizedString("Countryside & kitchen", "ကျေးလက်နှင့် မီးဖိုချောင်"), List.of(
                        new ItineraryBlock("morning", new LocalizedString("Bike the lagoon", "ရေအိုင်ဘေး စက်ဘီး"), new LocalizedString("Quiet lanes through Tra Que herb gardens.", "တရာကွေ့ ဟင်းသီးဟင်းရွက်ဥယျာဉ်များသို့ လမ်းငြိမ်။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Cooking class", "ချက်ပြုတ်သင်တန်း"), new LocalizedString("Market shop, then cook cao lầu and fresh rolls.", "ဈေးဝယ်၊ ထို့နောက် ကော်လော်နှင့် လိပ်စားချက်။"))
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
                        new ItineraryBlock("morning", new LocalizedString("Leave the city", "မြို့မှ ထွက်ခွာ"), new LocalizedString("Highway south, canal town arrival before lunch.", "တောင်ဘက်အဝေးပြေး၊ နေ့လည်မတိုင်မီ တူးမြောင်းမြို့။")),
                        new ItineraryBlock("afternoon", new LocalizedString("Orchard boat", "သစ်သီးခြံလှေ"), new LocalizedString("Drift past coconut and longan gardens.", "အုန်းနှင့် လုံဂန်ဥယျာဉ်များဘေး လှေစီး။")),
                        new ItineraryBlock("evening", new LocalizedString("Homestay supper", "နေအိမ်ညစာ"), new LocalizedString("Family kitchen, hammocks by the water.", "မိသားစုမီးဖိုချောင်၊ ရေဘေး ဟမ်းမော့။"))
                    ))
                )
            )
        );
    }

    static List<Homestay> homestays() {
        return List.of(
            new Homestay(
                "ta-van-ridge-house",
                new LocalizedString("Ta Van ridge house", "တာဗန် တောင်စောင်းအိမ်"),
                new LocalizedString("Sapa", "ဆာပါ"),
                new LocalizedString("Timber rooms overlooking terraces, hearth dinners, and village paths from the door.", "လယ်ကွင်းမြင်ကွင်းပါ သစ်သားအခန်းများ၊ မီးဖိုညစာနှင့် ရွာလမ်းများ။"),
                2,
                48,
                6,
                "/images/sapa.jpg",
                new LocalizedString("Rice terraces near Sapa village homestays", "ဆာပါရွာနေအိမ်အနီး စပါးလယ်ကွင်းများ"),
                List.of(
                    new LocalizedString("Shared family kitchen", "မျှဝေမိသားစု မီးဖိုချောင်"),
                    new LocalizedString("Hot shower", "ရေနွေးရေချိုး"),
                    new LocalizedString("Mountain view porch", "တောင်မြင်ကွင်း မျက်နှာစာ"),
                    new LocalizedString("Guided village walk add-on", "ရွာလမ်းလျှောက် ထပ်ဆောင်း")
                ),
                new LocalizedString("Hosts Mai & Dũng cook with garden herbs. Tell us if you need an earlier breakfast before trekking.", "အိမ်ရှင် Mai နှင့် Dũng သည် ဥယျာဉ်ဟင်းရွက်ဖြင့် ချက်သည်။ တောင်တက်မတိုင်မီ နံနက်စာစောစောလိုလျှင် ပြောပါ။")
            ),
            new Homestay(
                "hoi-an-courtyard-home",
                new LocalizedString("Hoi An courtyard home", "ဟွိုင်အန် အတွင်းပိုင်းအိမ်"),
                new LocalizedString("Hoi An", "ဟွိုင်အန်"),
                new LocalizedString("Quiet courtyard two lanes from the lantern streets — bikes, tea, and a late quiet return.", "မီးပုံးလမ်းမှ လမ်းနှစ်လမ်းအကွာ အေးငြိမ်းသော အတွင်းခြံ — စက်ဘီး၊ လက်ဖက်ရည်။"),
                3,
                55,
                4,
                "/images/hoi-an-house.jpg",
                new LocalizedString("Traditional wooden old house interior in Hoi An", "ဟွိုင်အန်ရှိ ရိုးရာသစ်သားအိမ် အတွင်းပိုင်း"),
                List.of(
                    new LocalizedString("Private courtyard", "ကိုယ်ပိုင် အတွင်းခြံ"),
                    new LocalizedString("Two bikes included", "စက်ဘီး ၂ စီး ပါ"),
                    new LocalizedString("Air-conditioned rooms", "လေအေးပေးအခန်းများ"),
                    new LocalizedString("Airport pickup (paid)", "လေဆိပ်ခေါ်ယူ (အခကြေးငွေ)")
                ),
                new LocalizedString("Lan and her mother keep a soft quiet after 10pm. Perfect if you want the old town without hotel noise.", "ည ၁၀ နာရီနောက်ပိုင်း တိတ်ဆိတ်စွာ ထားသည်။ ဟိုတယ်ဆူညံမှုမလိုသူများအတွက် သင့်တော်သည်။")
            ),
            new Homestay(
                "ben-tre-river-garden",
                new LocalizedString("Ben Tre river garden", "ဘန်ထရေး မြစ်ကမ်းဥယျာဉ်"),
                new LocalizedString("Mekong Delta", "မဲခေါင်မြစ်ဝ"),
                new LocalizedString("Hammocks under coconut palms, canal swimming for the brave, and fruit-breakfast mornings.", "အုန်းပင်အောက် ဟမ်းမော့၊ တူးမြောင်းရေကူးနှင့် သစ်သီးနံနက်စာ။"),
                1,
                36,
                8,
                "/images/mekong.jpg",
                new LocalizedString("Lush green Mekong Delta waterways", "စိမ်းလန်းသော မဲခေါင်မြစ်ဝ ရေလမ်းများ"),
                List.of(
                    new LocalizedString("Riverfront hammocks", "မြစ်ကမ်း ဟမ်းမော့"),
                    new LocalizedString("Home-cooked meals", "အိမ်ချက်အစားစာ"),
                    new LocalizedString("Kayak for guests", "ဧည့်သည်အတွက် ကယပ်"),
                    new LocalizedString("Fan rooms + mosquito nets", "ပန်ကာအခန်း + ခြင်ထောင်")
                ),
                new LocalizedString("Uncle Minh can arrange a dawn sampan if you want the floating market without a big group.", "ရေပေါ်ဈေးကို အုပ်စုကြီးမပါဘဲ သွားချင်လျှင် အန်ကယ် Minh က မိုးသောက်လှေ စီစဉ်ပေးနိုင်သည်။")
            )
        );
    }
}
