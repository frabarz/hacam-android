use std::ffi::c_int;
use std::os::fd::{FromRawFd, OwnedFd};
use std::sync::{Mutex, MutexGuard};

use chrono::Datelike as _;
use hacam_lib_rs::cam::{HaCam, LiveViewFrame, ThermalStatus};
use hacam_lib_rs::settings::{LiveViewResolution, PictureOrientation, SettingType};
use hacam_lib_rs::util::CamUtil;
use hacam_lib_rs::CamError;
use tokio::runtime::Runtime;

/// One JNI-owned camera session: Tokio runtime, camera, and cached identity strings.
pub struct Session {
    runtime: Runtime,
    cam: Mutex<HaCam>,
    model: String,
    firmware: String,
    protocol_version: String,
}

impl Session {
    pub fn open(fd: c_int) -> Result<Box<Session>, CamError> {
        let dup = unsafe { libc::dup(fd) };
        if dup < 0 {
            return Err(CamError::Io(std::io::Error::last_os_error()));
        }
        let owned = unsafe { OwnedFd::from_raw_fd(dup) };
        let mut cam = HaCam::from_owned_fd(owned)?;
        let runtime = tokio::runtime::Builder::new_current_thread()
            .enable_time()
            .build()
            .map_err(CamError::Io)?;

        let (model, firmware, protocol_version) = runtime.block_on(async {
            cam.reset_usb().await?;
            cam.initialize_comm().await?;
            let model = cam.get_camera_model().await?.unwrap_or_default();
            let firmware = cam.get_camera_info().await?.unwrap_or_default();
            let protocol_version = cam.get_scsi_version().await?.unwrap_or_default();
            let _ = cam.get_camera_status().await?;
            Ok::<_, CamError>((model, firmware, protocol_version))
        })?;

        Ok(Box::new(Session {
            runtime,
            cam: Mutex::new(cam),
            model,
            firmware,
            protocol_version,
        }))
    }

    fn cam(&self) -> MutexGuard<'_, HaCam> {
        self.cam.lock().unwrap_or_else(|e| e.into_inner())
    }

    pub fn model(&self) -> &str { &self.model }
    pub fn firmware(&self) -> &str { &self.firmware }
    pub fn protocol_version(&self) -> &str { &self.protocol_version }

    pub fn thermal(&self) -> Result<i32, CamError> {
        let mut cam = self.cam();
        let (_, thermal) = self.runtime.block_on(cam.get_camera_status())?;
        Ok(thermal as i32)
    }

    pub fn start_live(&self, code: i32) -> Result<(), CamError> {
        let res = LiveViewResolution::try_from(code as i8).map_err(|_| CamError::InvalidFormat)?;
        let mut cam = self.cam();
        self.runtime.block_on(cam.start_live_view(res))
    }

    pub fn stop_live(&self) -> Result<(), CamError> {
        let mut cam = self.cam();
        self.runtime.block_on(cam.stop_live_view())
    }

    pub fn next_frame(&self) -> Result<Option<(ThermalStatus, LiveViewFrame)>, CamError> {
        let mut cam = self.cam();
        self.runtime.block_on(cam.try_get_live_view_frame())
    }

    pub fn take_photo(&self, orientation_code: i32, was_live: bool) -> Result<Vec<u8>, CamError> {
        let orientation = PictureOrientation::try_from(orientation_code as i8)
            .map_err(|_| CamError::InvalidFormat)?;
        let mut cam = self.cam();
        self.runtime.block_on(cam.take_picture_and_get(
            orientation,
            None::<fn(Vec<u8>)>,
            was_live,
        ))
    }

    pub fn start_recording(&self) -> Result<(), CamError> {
        let mut cam = self.cam();
        self.runtime.block_on(cam.start_recording())
    }

    pub fn stop_recording(&self) -> Result<(), CamError> {
        let mut cam = self.cam();
        self.runtime.block_on(cam.stop_recording())
    }

    pub fn power_off(&self) -> Result<(), CamError> {
        let mut cam = self.cam();
        self.runtime.block_on(cam.power_off())
    }

    pub fn keep_alive(&self) -> Result<(), CamError> {
        let mut cam = self.cam();
        self.runtime.block_on(cam.send_keepalive())
    }

    pub fn read_setting(&self, code: i32) -> Result<i32, CamError> {
        let setting = SettingType::try_from(code as i8).map_err(|_| CamError::InvalidFormat)?;
        let mut cam = self.cam();
        Ok(self.runtime.block_on(cam.read_setting(setting))? as i32)
    }

    pub fn write_setting(&self, code: i32, value: i32) -> Result<(), CamError> {
        let setting = SettingType::try_from(code as i8).map_err(|_| CamError::InvalidFormat)?;
        let mut cam = self.cam();
        self.runtime.block_on(cam.write_setting(setting, value as u8))
    }

    pub fn sync_datetime(&self) -> Result<(), CamError> {
        let mut cam = self.cam();
        self.runtime.block_on(async {
            let mut settings = cam.read_all_settings().await?;
            let now = chrono::Local::now().naive_local();
            settings.date_time = now;
            let _ = settings.date_time.year();
            cam.write_all_settings(settings).await
        })
    }
}
