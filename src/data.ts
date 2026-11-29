import type { Homestay, Tour } from "./types.js";

export const tours: Tour[] = [
  {
    slug: "ha-long-sapa-loop",
    title: {
      en: "Ha Long & Sapa loop",
      my: "ဟာလောင်နှင့် ဆာပါ လှည့်ပတ်ခရီး",
    },
    region: { en: "Northern Vietnam", my: "မြောက်ပိုင်း ဗီယက်နမ်" },
    summary: {
      en: "Bay kayaking, overnight junk boat, then mountain villages and terrace walks.",
      my: "ပင်လယ်ကွေ့ ကယပ်၊ တစ်ညတာ ဘုတ်စီး၊ ထို့နောက် တောင်ရွာများနှင့် လယ်ကွင်းလမ်းလျှောက်။",
    },
    days: 5,
    priceFromUsd: 780,
    image: "/images/ha-long.jpg",
    imageAlt: {
      en: "Limestone islets rising from Ha Long Bay mist",
      my: "ဟာလောင်ပင်လယ်ကွေ့မှ ထုံးကျောက်ကျွန်းငယ်များ",
    },
    inclusions: [
      { en: "Private transfers Hanoi ↔ Ha Long ↔ Sapa", my: "ဟနွိုင်း ↔ ဟာလောင် ↔ ဆာပါ ယာဉ်များ" },
      { en: "1 night junk boat with meals", my: "အစားအသောက်ပါ တစ်ညတာ ဘုတ်" },
      { en: "Local mountain guide (2 days)", my: "တောင်ဒေသ လမ်းညွှန် (၂ ရက်)" },
      { en: "Homestay dinner in Ta Van", my: "တာဗန်ရှိ နေအိမ်ညစာ" },
    ],
    itinerary: [
      {
        day: 1,
        title: { en: "Hanoi to Ha Long", my: "ဟနွိုင်းမှ ဟာလောင်" },
        blocks: [
          {
            part: "morning",
            title: { en: "Depart Hanoi", my: "ဟနွိုင်းမှ ထွက်ခွာ" },
            detail: {
              en: "Hotel pickup, coastal highway, pier check-in.",
              my: "ဟိုတယ်မှ ခေါ်ယူ၊ ကမ်းရိုးတန်းလမ်း၊ ဆိပ်ကမ်း check-in။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Bay cruise & kayak", my: "ပင်လယ်ကွေ့ စီးခြင်းနှင့် ကယပ်" },
            detail: {
              en: "Quiet lagoons between karst towers.",
              my: "ကျောက်တောင်များကြား အေးငြိမ်းသော ရေအိုင်များ။",
            },
          },
          {
            part: "evening",
            title: { en: "Dinner on deck", my: "ဘုတ်ပေါ်ညစာ" },
            detail: {
              en: "Fresh seafood, night sky over the bay.",
              my: "ပင်လယ်စာလတ်ဆတ်၊ ပင်လယ်ကွေ့အထက် ညကောင်းကင်။",
            },
          },
        ],
      },
      {
        day: 2,
        title: { en: "Bay morning → Sapa road", my: "ပင်လယ်ကွေ့နံနက် → ဆာပါလမ်း" },
        blocks: [
          {
            part: "morning",
            title: { en: "Tai Chi & brunch", my: "တိုင်ချီနှင့် နံနက်စာ" },
            detail: {
              en: "Light stretch on deck, then sail toward the pier.",
              my: "ဘုတ်ပေါ် လေ့ကျင့်ခန်းပေါ့ပေါ့၊ ထို့နောက် ဆိပ်ကမ်းသို့။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Transfer toward Sapa", my: "ဆာပါဘက်သို့ ခရီး" },
            detail: {
              en: "Scenic drive into the Hoàng Liên mountains.",
              my: "ဟွမ်လျန်တောင်တန်းသို့ ရှုခင်းလမ်း။",
            },
          },
          {
            part: "evening",
            title: { en: "Sapa town arrival", my: "ဆာပါမြို့ ရောက်ရှိ" },
            detail: {
              en: "Settle in, short walk to the church square.",
              my: "တည်းခို၊ ဘုရားကျောင်းရင်ပြင်သို့ လမ်းတို။",
            },
          },
        ],
      },
      {
        day: 3,
        title: { en: "Muong Hoa valley", my: "မွန်ဟွာ ချိုင့်ဝှမ်း" },
        blocks: [
          {
            part: "morning",
            title: { en: "Terrace walk", my: "လယ်ကွင်းလမ်းလျှောက်" },
            detail: {
              en: "Guided path through rice terraces with village stops.",
              my: "ရွာများရပ်ကာ စပါးလယ်ကွင်းလမ်း လိုက်ပါ။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Homestay lunch", my: "နေအိမ်နေ့လည်စာ" },
            detail: {
              en: "Shared table with the host family in Ta Van.",
              my: "တာဗန်အိမ်ရှင်မိသားစုနှင့် စားပွဲမျှဝေ။",
            },
          },
          {
            part: "evening",
            title: { en: "Free valley dusk", my: "ချိုင့်ဝှမ်း ညနေအလင်း" },
            detail: {
              en: "Optional weaving visit or rest by the stream.",
              my: "ရက်ကန်းကြည့်ခြင်း သို့မဟုတ် စမ်းချောင်းဘေး အနားယူ။",
            },
          },
        ],
      },
      {
        day: 4,
        title: { en: "Cat Cat & Lao Chai", my: "ကတ်ကတ်နှင့် လာအိုချိုင်" },
        blocks: [
          {
            part: "morning",
            title: { en: "Waterfall path", my: "ရေတံခွန်လမ်း" },
            detail: {
              en: "Descend Cat Cat village with craft stalls along the stream.",
              my: "ကတ်ကတ်ရွာသို့ ဆင်း၊ စမ်းချောင်းဘေး လက်မှုပစ္စည်းဆိုင်များ။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Ridge viewpoints", my: "တောင်စောင်း မြင်ကွင်း" },
            detail: {
              en: "Photo stops above Lao Chai terraces.",
              my: "လာအိုချိုင် လယ်ကွင်းအထက် ဓာတ်ပုံရပ်များ။",
            },
          },
          {
            part: "evening",
            title: { en: "Market supper", my: "ဈေးညစာ" },
            detail: {
              en: "Try Sapa grilled skewers back in town.",
              my: "မြို့တွင်း ဆာပါ ကင်စားများ စမ်းသုံး။",
            },
          },
        ],
      },
      {
        day: 5,
        title: { en: "Return to Hanoi", my: "ဟနွိုင်းသို့ ပြန်" },
        blocks: [
          {
            part: "morning",
            title: { en: "Mountain departure", my: "တောင်မှ ထွက်ခွာ" },
            detail: {
              en: "Breakfast, then highway south.",
              my: "နံနက်စာ၊ ထို့နောက် တောင်ဘက်အဝေးပြေး။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Hanoi drop-off", my: "ဟနွိုင်း ချပေး" },
            detail: {
              en: "Arrive late afternoon at your hotel or station.",
              my: "ညနေပိုင်း ဟိုတယ် သို့မဟုတ် ဘူတာသို့ ရောက်ရှိ။",
            },
          },
        ],
      },
    ],
  },
  {
    slug: "hoi-an-hue-heritage",
    title: {
      en: "Hoi An & Hue heritage",
      my: "ဟွိုင်အန်နှင့် ဟွေ အမွေအနှစ်ခရီး",
    },
    region: { en: "Central coast", my: "အလယ်ပိုင်း ကမ်းရိုးတန်း" },
    summary: {
      en: "Lantern old town, tailor fittings, imperial citadel, and lagoon cycling.",
      my: "မီးပုံးမြို့ဟောင်း၊ အထည်ချုပ်၊ နန်းတော်မြို့ရိုးနှင့် ရေအိုင်စက်ဘီး။",
    },
    days: 4,
    priceFromUsd: 620,
    image: "/images/hoi-an.jpg",
    imageAlt: {
      en: "Lantern-lit street in Hoi An ancient town",
      my: "ဟွိုင်အန်မြို့ဟောင်းရှိ မီးပုံးလမ်း",
    },
    inclusions: [
      { en: "Da Nang airport transfers", my: "ဒါနန်းလေဆိပ် ယာဉ်" },
      { en: "Private Hue day with driver", my: "ဟွေ တစ်နေ့တာ ယာဉ်မောင်းပါ" },
      { en: "Bike rental in Hoi An", my: "ဟွိုင်အန် စက်ဘီးငှား" },
      { en: "Cooking class lunch", my: "ချက်ပြုတ်သင်တန်းနေ့လည်စာ" },
    ],
    itinerary: [
      {
        day: 1,
        title: { en: "Arrive Hoi An", my: "ဟွိုင်အန် ရောက်ရှိ" },
        blocks: [
          {
            part: "afternoon",
            title: { en: "Old town orientation", my: "မြို့ဟောင်း လမ်းညွှန်" },
            detail: {
              en: "Thu Bon riverfront, Japanese bridge, cafe stop.",
              my: "သူဘွန်မြစ်ကမ်း၊ ဂျပန်တံတား၊ ကော်ဖီရပ်။",
            },
          },
          {
            part: "evening",
            title: { en: "Lantern hour", my: "မီးပုံးအချိန်" },
            detail: {
              en: "Walk after dark when shops glow silk and paper.",
              my: "ညဘက် ပိုးနှင့် စက္ကူမီးပုံးများ လင်းသောအခါ လမ်းလျှောက်။",
            },
          },
        ],
      },
      {
        day: 2,
        title: { en: "Countryside & kitchen", my: "ကျေးလက်နှင့် မီးဖိုချောင်" },
        blocks: [
          {
            part: "morning",
            title: { en: "Bike the lagoon", my: "ရေအိုင်ဘေး စက်ဘီး" },
            detail: {
              en: "Quiet lanes through Tra Que herb gardens.",
              my: "တရာကွေ့ ဟင်းသီးဟင်းရွက်ဥယျာဉ်များသို့ လမ်းငြိမ်။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Cooking class", my: "ချက်ပြုတ်သင်တန်း" },
            detail: {
              en: "Market shop, then cook cao lầu and fresh rolls.",
              my: "ဈေးဝယ်၊ ထို့နောက် ကော်လော်နှင့် လိပ်စားချက်။",
            },
          },
        ],
      },
      {
        day: 3,
        title: { en: "Hue imperial day", my: "ဟွေ နန်းတော်နေ့" },
        blocks: [
          {
            part: "morning",
            title: { en: "Citadel & tombs", my: "မြို့ရိုးနှင့် သင်္ချိုင်း" },
            detail: {
              en: "Guided walk through the Forbidden Purple City grounds.",
              my: "နန်းတော်အတွင်းပိုင်းကို လမ်းညွှန်နှင့် လိုက်ပါ။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Perfume River return", my: "ရေမွှေးမြစ် ပြန်လမ်း" },
            detail: {
              en: "Optional boat, then drive back to Hoi An.",
              my: "လှေစီးရွေးချယ်နိုင်၊ ထို့နောက် ဟွိုင်အန်သို့ ပြန်။",
            },
          },
        ],
      },
      {
        day: 4,
        title: { en: "Tailor & departure", my: "အထည်ချုပ်နှင့် ထွက်ခွာ" },
        blocks: [
          {
            part: "morning",
            title: { en: "Final fittings", my: "နောက်ဆုံး တိုင်းတာ" },
            detail: {
              en: "Pick up custom pieces, last cafe by the river.",
              my: "အထည်ယူ၊ မြစ်ကမ်း ကော်ဖီ နောက်ဆုံးခွက်။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Transfer to Da Nang", my: "ဒါနန်းသို့ ယာဉ်" },
            detail: {
              en: "Airport or hotel drop based on your flight.",
              my: "လေယာဉ်အလိုက် လေဆိပ် သို့မဟုတ် ဟိုတယ်သို့။",
            },
          },
        ],
      },
    ],
  },
  {
    slug: "mekong-delta-slow",
    title: {
      en: "Mekong delta slow days",
      my: "မဲခေါင်မြစ်ဝ ဖြည်းဖြည်းခရီး",
    },
    region: { en: "Mekong Delta", my: "မဲခေါင်မြစ်ဝကျွန်းပေါ်" },
    summary: {
      en: "Floating markets at dawn, orchard boats, and a riverside homestay night.",
      my: "မိုးသောက် ရေပေါ်ဈေး၊ သစ်သီးခြံလှေများနှင့် မြစ်ကမ်းနေအိမ်တစ်ည။",
    },
    days: 3,
    priceFromUsd: 340,
    image: "/images/mekong-boat.jpg",
    imageAlt: {
      en: "Ferry and wooden boats on a Mekong Delta river",
      my: "မဲခေါင်မြစ်ဝရှိ သင်္ဘောနှင့် သစ်သားလှေများ",
    },
    inclusions: [
      { en: "Saigon round-trip transfer", my: "ဆိုင်ဂုံ အသွားအပြန်ယာဉ်" },
      { en: "Private sampan morning", my: "နံနက်ပိုင်း ကိုယ်ပိုင်လှေ" },
      { en: "1 night riverside homestay", my: "မြစ်ကမ်းနေအိမ် တစ်ည" },
      { en: "Tropical fruit tasting", my: "အပူပိုင်းသစ်သီး စမ်းသုံး" },
    ],
    itinerary: [
      {
        day: 1,
        title: { en: "Saigon to Cai Be", my: "ဆိုင်ဂုံမှ ကိုင်ဘေ" },
        blocks: [
          {
            part: "morning",
            title: { en: "Leave the city", my: "မြို့မှ ထွက်ခွာ" },
            detail: {
              en: "Highway south, canal town arrival before lunch.",
              my: "တောင်ဘက်အဝေးပြေး၊ နေ့လည်မတိုင်မီ တူးမြောင်းမြို့။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Orchard boat", my: "သစ်သီးခြံလှေ" },
            detail: {
              en: "Drift past coconut and longan gardens.",
              my: "အုန်းနှင့် လုံဂန်ဥယျာဉ်များဘေး လှေစီး။",
            },
          },
          {
            part: "evening",
            title: { en: "Homestay supper", my: "နေအိမ်ညစာ" },
            detail: {
              en: "Family kitchen, hammocks by the water.",
              my: "မိသားစုမီးဖိုချောင်၊ ရေဘေး ဟမ်းမော့။",
            },
          },
        ],
      },
      {
        day: 2,
        title: { en: "Floating market dawn", my: "ရေပေါ်ဈေး မိုးသောက်" },
        blocks: [
          {
            part: "morning",
            title: { en: "Cai Rang boats", my: "ကိုင်ရန်း လှေများ" },
            detail: {
              en: "Watch traders barter from boat to boat.",
              my: "လှေအချင်းချင်း ရောင်းဝယ်မှုကို ကြည့်ရှု။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Island siesta", my: "ကျွန်းပေါ် အနားယူ" },
            detail: {
              en: "Nap in hammocks, coconut candy workshop nearby.",
              my: "ဟမ်းမော့အိပ်၊ အနီးအုန်းသကြား အလုပ်ရုံ။",
            },
          },
          {
            part: "evening",
            title: { en: "River dinner", my: "မြစ်ကမ်းညစာ" },
            detail: {
              en: "Grilled fish with the host family.",
              my: "အိမ်ရှင်မိသားစုနှင့် ငါးကင်။",
            },
          },
        ],
      },
      {
        day: 3,
        title: { en: "Slow canal return", my: "တူးမြောင်း ဖြည်းဖြည်းပြန်" },
        blocks: [
          {
            part: "morning",
            title: { en: "Coffee & checkout", my: "ကော်ဖီနှင့် ထွက်ခွာ" },
            detail: {
              en: "Vietnamese coffee by the canal, pack bags.",
              my: "တူးမြောင်းဘေး ကော်ဖီ၊ အိတ်ထုပ်။",
            },
          },
          {
            part: "afternoon",
            title: { en: "Back to Saigon", my: "ဆိုင်ဂုံသို့ ပြန်" },
            detail: {
              en: "Arrive mid-afternoon at your city hotel.",
              my: "နေ့လည်ပိုင်း မြို့တွင်းဟိုတယ်သို့ ရောက်ရှိ။",
            },
          },
        ],
      },
    ],
  },
];

export const homestays: Homestay[] = [
  {
    slug: "ta-van-ridge-house",
    title: { en: "Ta Van ridge house", my: "တာဗန် တောင်စောင်းအိမ်" },
    region: { en: "Sapa", my: "ဆာပါ" },
    summary: {
      en: "Timber rooms overlooking terraces, hearth dinners, and village paths from the door.",
      my: "လယ်ကွင်းမြင်ကွင်းပါ သစ်သားအခန်းများ၊ မီးဖိုညစာနှင့် ရွာလမ်းများ။",
    },
    nightsHint: 2,
    priceFromUsd: 48,
    maxGuests: 6,
    image: "/images/sapa.jpg",
    imageAlt: {
      en: "Rice terraces near Sapa village homestays",
      my: "ဆာပါရွာနေအိမ်အနီး စပါးလယ်ကွင်းများ",
    },
    amenities: [
      { en: "Shared family kitchen", my: "မျှဝေမိသားစု မီးဖိုချောင်" },
      { en: "Hot shower", my: "ရေနွေးရေချိုး" },
      { en: "Mountain view porch", my: "တောင်မြင်ကွင်း ระเบောင့်" },
      { en: "Guided village walk add-on", my: "ရွာလမ်းလျှောက် ထပ်ဆောင်း" },
    ],
    hostNotes: {
      en: "Hosts Mai & Dũng cook with garden herbs. Tell us if you need an earlier breakfast before trekking.",
      my: "အိမ်ရှင် Mai နှင့် Dũng သည် ဥယျာဉ်ဟင်းရွက်ဖြင့် ချက်သည်။ တောင်တက်မတိုင်မီ နံနက်စာစောစောလိုလျှင် ပြောပါ။",
    },
  },
  {
    slug: "hoi-an-courtyard-home",
    title: { en: "Hoi An courtyard home", my: "ဟွိုင်အန် အတွင်းပိုင်းအိမ်" },
    region: { en: "Hoi An", my: "ဟွိုင်အန်" },
    summary: {
      en: "Quiet courtyard two lanes from the lantern streets — bikes, tea, and a late quiet return.",
      my: "မီးပုံးလမ်းမှ လမ်းနှစ်လမ်းအကွာ အေးငြိမ်းသော အတွင်းခြံ — စက်ဘီး၊ လက်ဖက်ရည်။",
    },
    nightsHint: 3,
    priceFromUsd: 55,
    maxGuests: 4,
    image: "/images/hoi-an-house.jpg",
    imageAlt: {
      en: "Traditional wooden old house interior in Hoi An",
      my: "ဟွိုင်အန်ရှိ ရိုးရာသစ်သားအိမ် အတွင်းပိုင်း",
    },
    amenities: [
      { en: "Private courtyard", my: "ကိုယ်ပိုင် အတွင်းခြံ" },
      { en: "Two bikes included", my: "စက်ဘီး ၂ စီး ပါ" },
      { en: "Air-conditioned rooms", my: "လေအေးပေးအခန်းများ" },
      { en: "Airport pickup (paid)", my: "လေဆိပ်ခေါ်ယူ (အခကြေးငွေ)" },
    ],
    hostNotes: {
      en: "Lan and her mother keep a soft quiet after 10pm. Perfect if you want the old town without hotel noise.",
      my: "ည ၁၀ နာရီနောက်ပိုင်း တိတ်ဆိတ်စွာ ထားသည်။ ဟိုတယ်ဆူညံမှုမလိုသူများအတွက် သင့်တော်သည်။",
    },
  },
  {
    slug: "ben-tre-river-garden",
    title: { en: "Ben Tre river garden", my: "ဘန်ထရေး မြစ်ကမ်းဥယျာဉ်" },
    region: { en: "Mekong Delta", my: "မဲခေါင်မြစ်ဝ" },
    summary: {
      en: "Hammocks under coconut palms, canal swimming for the brave, and fruit-breakfast mornings.",
      my: "အုန်းပင်အောက် ဟမ်းမော့၊ တူးမြောင်းရေကူးနှင့် သစ်သီးနံနက်စာ။",
    },
    nightsHint: 1,
    priceFromUsd: 36,
    maxGuests: 8,
    image: "/images/mekong.jpg",
    imageAlt: {
      en: "Lush green Mekong Delta waterways",
      my: "စိမ်းလန်းသော မဲခေါင်မြစ်ဝ ရေလမ်းများ",
    },
    amenities: [
      { en: "Riverfront hammocks", my: "မြစ်ကမ်း ဟမ်းမော့" },
      { en: "Home-cooked meals", my: "အိမ်ချက်အစားစာ" },
      { en: "Kayak for guests", my: "ဧည့်သည်အတွက် ကယပ်" },
      { en: "Fan rooms + mosquito nets", my: "ပန်ကာအခန်း + ခြင်ထောင်" },
    ],
    hostNotes: {
      en: "Uncle Minh can arrange a dawn sampan if you want the floating market without a big group.",
      my: "ရေပေါ်ဈေးကို အုပ်စုကြီးမပါဘဲ သွားချင်လျှင် အန်ကယ် Minh က မိုးသောက်လှေ စီစဉ်ပေးနိုင်သည်။",
    },
  },
];

export function getTour(slug: string): Tour | undefined {
  return tours.find((tour) => tour.slug === slug);
}

export function getHomestay(slug: string): Homestay | undefined {
  return homestays.find((stay) => stay.slug === slug);
}

export const bookingTargets = [
  ...tours.map((tour) => ({
    value: `tour:${tour.slug}`,
    kind: "tour" as const,
    label: tour.title,
  })),
  ...homestays.map((stay) => ({
    value: `homestay:${stay.slug}`,
    kind: "homestay" as const,
    label: stay.title,
  })),
];
