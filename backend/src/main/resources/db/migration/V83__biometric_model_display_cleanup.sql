-- Device-model catalogue copy is customer-facing in activity logs. V7 seeded
-- internal lab-verification scratchpad notes ("verify exact model at lab
-- time") and the eSSL entry repeated the vendor prefix. Clean the eSSL entry;
-- BiometricDeviceServiceImpl now adds the vendor at most once.
update biometric_device_models
   set model = 'OEM terminal'
 where vendor = 'eSSL'
   and model = 'eSSL OEM terminals (verify exact model at lab time)';
