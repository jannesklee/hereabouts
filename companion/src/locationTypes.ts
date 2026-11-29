// Shared by backgroundLocation.ts (Android) and backgroundLocation.ios.ts.

/** One location as the background task receives it (same shape as expo-location's). */
export interface LocationObject {
  coords: {
    latitude: number;
    longitude: number;
    altitude?: number | null;
    accuracy?: number | null;
    altitudeAccuracy?: number | null;
    heading?: number | null;
    speed?: number | null;
  };
  timestamp: number;
  mocked?: boolean;
}

export interface BackgroundLocationOptions {
  /** Aim for one location every this many milliseconds */
  timeInterval: number;
  /** Only report after moving this many metres (0: regardless of movement) */
  distanceInterval: number;
  /** Android: the notification shown while sharing */
  foregroundService: {
    notificationTitle: string;
    notificationBody: string;
    notificationColor?: string;
  };
}
