// Background location on iOS: expo-location (on Android it's
// backgroundLocation.ts, see there why). Not built or tested on iOS yet.
import * as Location from 'expo-location';
import type { BackgroundLocationOptions } from './locationTypes';

export async function requestForegroundPermission(): Promise<boolean> {
  const { status } = await Location.requestForegroundPermissionsAsync();
  return status === 'granted';
}

export async function requestBackgroundPermission(): Promise<boolean> {
  const { status } = await Location.requestBackgroundPermissionsAsync();
  return status === 'granted';
}

export function startLocationUpdates(
  taskName: string,
  options: BackgroundLocationOptions,
): Promise<void> {
  return Location.startLocationUpdatesAsync(taskName, {
    accuracy: Location.Accuracy.High,
    timeInterval: options.timeInterval,
    distanceInterval: options.distanceInterval,
    pausesUpdatesAutomatically: false,
    activityType: Location.ActivityType.Other,
    showsBackgroundLocationIndicator: true, // the blue pill in the status bar
  });
}

export function stopLocationUpdates(taskName: string): Promise<void> {
  return Location.stopLocationUpdatesAsync(taskName);
}

export function hasStartedLocationUpdates(taskName: string): Promise<boolean> {
  return Location.hasStartedLocationUpdatesAsync(taskName);
}
