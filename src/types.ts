export type LocalizedString = {
  en: string;
  my: string;
};

export type DayPart = "morning" | "afternoon" | "evening";

export type ItineraryBlock = {
  part: DayPart;
  title: LocalizedString;
  detail: LocalizedString;
};

export type TourDay = {
  day: number;
  title: LocalizedString;
  blocks: ItineraryBlock[];
};

export type Tour = {
  slug: string;
  title: LocalizedString;
  region: LocalizedString;
  summary: LocalizedString;
  days: number;
  priceFromUsd: number;
  image: string;
  imageAlt: LocalizedString;
  inclusions: LocalizedString[];
  itinerary: TourDay[];
};

export type Homestay = {
  slug: string;
  title: LocalizedString;
  region: LocalizedString;
  summary: LocalizedString;
  nightsHint: number;
  priceFromUsd: number;
  maxGuests: number;
  image: string;
  imageAlt: LocalizedString;
  amenities: LocalizedString[];
  hostNotes: LocalizedString;
};

export type BookingInterest = "tour" | "homestay" | "both";

export type BookingInquiry = {
  id: string;
  name: string;
  email: string;
  phone?: string;
  interest: BookingInterest;
  selection?: string;
  checkIn: string;
  checkOut: string;
  guests: number;
  message?: string;
  createdAt: string;
};
