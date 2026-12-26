//! Pure wire-format helpers for the CV60 protocol.

use crate::{CamError, CamResult};

/// One parsed live-view reply chunk.
pub(crate) struct LiveFrameChunk {
    pub thermal: u8,
    pub resolution_code: u8,
    pub is_last: bool,
    pub payload: Vec<u8>,
}

/// Parses one GET_LIVE_VIEW_FRAME reply. Status 1 means no frame is ready.
pub(crate) fn parse_live_frame_chunk(data: &[u8]) -> CamResult<Option<LiveFrameChunk>> {
    let status = *data.first().ok_or(CamError::InvalidLength { expected: 1, received: 0 })?;
    if status == 1 {
        return Ok(None);
    }
    if status != 0 {
        return Err(CamError::InvalidFormat);
    }
    if data.len() < 32 {
        return Err(CamError::InvalidLength { expected: 32, received: data.len() });
    }
    let len = u32::from_le_bytes(data[28..32].try_into().unwrap()) as usize;
    let end = 32usize.checked_add(len).ok_or(CamError::InvalidFormat)?;
    if data.len() < end {
        return Err(CamError::InvalidLength { expected: end, received: data.len() });
    }
    Ok(Some(LiveFrameChunk {
        thermal: data[20],
        resolution_code: data[4],
        is_last: data[1] == 1,
        payload: data[32..end].to_vec(),
    }))
}

#[cfg(test)]
mod tests {
    #[test]
    fn not_ready_live_chunk_returns_none() {
        assert!(super::parse_live_frame_chunk(&[1]).unwrap().is_none());
    }

    #[test]
    fn ready_live_chunk_parses_header_and_payload() {
        let mut chunk = vec![0u8; 32 + 3];
        chunk[1] = 1;
        chunk[4] = 9;
        chunk[20] = 1;
        chunk[28..32].copy_from_slice(&3u32.to_le_bytes());
        chunk[32..35].copy_from_slice(&[0xaa, 0xbb, 0xcc]);
        let c = super::parse_live_frame_chunk(&chunk).unwrap().unwrap();
        assert_eq!((c.thermal, c.resolution_code, c.is_last), (1, 9, true));
        assert_eq!(c.payload, vec![0xaa, 0xbb, 0xcc]);
    }

    #[test]
    fn live_chunk_with_truncated_payload_is_invalid() {
        let mut chunk = vec![0u8; 32];
        chunk[28..32].copy_from_slice(&10u32.to_le_bytes());
        assert!(super::parse_live_frame_chunk(&chunk).is_err());
    }

    #[test]
    fn ultra_live_resolution_is_code_11_at_3840x1920() {
        use crate::settings::{LiveViewResolution, Resolution};
        assert_eq!(LiveViewResolution::Ultra as i8, 11);
        assert_eq!((LiveViewResolution::Ultra.w(), LiveViewResolution::Ultra.h()), (3840, 1920));
    }

    #[test]
    fn header_encodes_cbw_fields() {
        let cmd = [0i8; 16];
        let buf = crate::cam::test_make_cmd_header(&cmd, 65536, true, 0x01020304).unwrap();
        assert_eq!(&buf[0..4], b"USBC");
        assert_eq!(&buf[4..8], &[1, 2, 3, 4]);
        assert_eq!(&buf[8..12], &[0, 0, 1, 0]);
        assert_eq!(&buf[12..15], &[0x80, 0, 0x10]);
        assert_eq!(buf.len(), 31);
    }
}
