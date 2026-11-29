import cors from "cors";
import express from "express";
import { z } from "zod";
import {
  bookingTargets,
  getHomestay,
  getTour,
  homestays,
  tours,
} from "./data.js";
import type { BookingInquiry } from "./types.js";

const PORT = Number(process.env.PORT ?? 4851);
const CORS_ORIGIN = process.env.CORS_ORIGIN ?? "http://localhost:3847";

const app = express();
const bookings: BookingInquiry[] = [];

app.use(
  cors({
    origin: CORS_ORIGIN.split(",").map((value) => value.trim()),
  }),
);
app.use(express.json());

app.get("/api/health", (_req, res) => {
  res.json({ ok: true, service: "an-viet-api" });
});

app.get("/api/tours", (_req, res) => {
  res.json(tours);
});

app.get("/api/tours/:slug", (req, res) => {
  const tour = getTour(req.params.slug);
  if (!tour) {
    res.status(404).json({ error: "Tour not found" });
    return;
  }
  res.json(tour);
});

app.get("/api/homestays", (_req, res) => {
  res.json(homestays);
});

app.get("/api/homestays/:slug", (req, res) => {
  const stay = getHomestay(req.params.slug);
  if (!stay) {
    res.status(404).json({ error: "Homestay not found" });
    return;
  }
  res.json(stay);
});

app.get("/api/booking-targets", (_req, res) => {
  res.json(bookingTargets);
});

const bookingSchema = z.object({
  name: z.string().trim().min(1),
  email: z.string().trim().email(),
  phone: z.string().trim().optional(),
  interest: z.enum(["tour", "homestay", "both"]),
  selection: z.string().trim().optional(),
  checkIn: z.string().trim().min(1),
  checkOut: z.string().trim().min(1),
  guests: z.coerce.number().int().min(1).max(20),
  message: z.string().trim().optional(),
});

app.post("/api/bookings", (req, res) => {
  const parsed = bookingSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({
      error: "Invalid booking inquiry",
      details: parsed.error.flatten(),
    });
    return;
  }

  const inquiry: BookingInquiry = {
    id: `bk_${Date.now()}`,
    ...parsed.data,
    createdAt: new Date().toISOString(),
  };
  bookings.unshift(inquiry);

  res.status(201).json({
    ok: true,
    inquiry: {
      id: inquiry.id,
      createdAt: inquiry.createdAt,
    },
  });
});

app.get("/api/bookings", (_req, res) => {
  res.json(bookings);
});

app.listen(PORT, () => {
  console.log(`An Việt API listening on http://localhost:${PORT}`);
});
