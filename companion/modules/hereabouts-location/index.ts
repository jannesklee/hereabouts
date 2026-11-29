// Android only: background location without Google Play services, see
// android/src/main/java/de/jannesklee/hereabouts/location/HereaboutsLocationModule.kt.
// The app uses it through src/backgroundLocation.ts.
import { requireNativeModule } from 'expo';
import type { BackgroundLocationOptions } from '../../src/locationTypes';

interface HereaboutsLocationModule {
  startLocationUpdatesAsync(taskName: string, options: BackgroundLocationOptions): Promise<void>;
  stopLocationUpdatesAsync(taskName: string): Promise<void>;
  hasStartedLocationUpdatesAsync(taskName: string): Promise<boolean>;
}

export default requireNativeModule<HereaboutsLocationModule>('HereaboutsLocation');
