// Background location on Android: modules/hereabouts-location, which uses
// Android's own location service instead of Google Play services (F-Droid
// doesn't allow Google's library, and phones without Google services need
// it). iOS uses expo-location instead: backgroundLocation.ios.ts. Metro
// picks the file for the platform, so Android never loads expo-location.
import { PermissionsAndroid, Platform } from 'react-native';
import HereaboutsLocation from '../modules/hereabouts-location';
import type { BackgroundLocationOptions } from './locationTypes';

const { ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, ACCESS_BACKGROUND_LOCATION } =
  PermissionsAndroid.PERMISSIONS;

export async function requestForegroundPermission(): Promise<boolean> {
  const result = await PermissionsAndroid.requestMultiple([
    ACCESS_FINE_LOCATION,
    ACCESS_COARSE_LOCATION,
  ]);
  // "Approximate" (coarse only) is enough to share, just less precise
  return (
    result[ACCESS_FINE_LOCATION] === PermissionsAndroid.RESULTS.GRANTED ||
    result[ACCESS_COARSE_LOCATION] === PermissionsAndroid.RESULTS.GRANTED
  );
}

export async function requestBackgroundPermission(): Promise<boolean> {
  // A permission of its own only since Android 10. From Android 11 on, asking
  // for it opens the app's location settings ("Allow all the time").
  if (Number(Platform.Version) < 29) return true;
  const result = await PermissionsAndroid.request(ACCESS_BACKGROUND_LOCATION);
  return result === PermissionsAndroid.RESULTS.GRANTED;
}

export function startLocationUpdates(
  taskName: string,
  options: BackgroundLocationOptions,
): Promise<void> {
  return HereaboutsLocation.startLocationUpdatesAsync(taskName, options);
}

export function stopLocationUpdates(taskName: string): Promise<void> {
  return HereaboutsLocation.stopLocationUpdatesAsync(taskName);
}

export function hasStartedLocationUpdates(taskName: string): Promise<boolean> {
  return HereaboutsLocation.hasStartedLocationUpdatesAsync(taskName);
}
