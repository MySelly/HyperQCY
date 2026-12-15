package dev.hyperqcy.protocol

/**
 * Command ids carried inside a [QcyFrame].
 *
 * These integers are the unified command table shared by the official QCY 4.0.7 app
 * (`DataBean.CMDID_*`) and OpenQCY-Desktop (`QcyCommands.cs` opcodes). Each constant's
 * KDoc names the APK constant, the OpenQCY name where it differs, and the payload shape.
 */
object QcyCommandId {
    /** APK `CMDID_RESET_DEFAULT`: clear user settings. Payload `[0]`. */
    const val RESET_DEFAULT = 1

    /** APK `CMDID_CLEAR_PAIR`: clear pairing. Payload `[0]`. */
    const val CLEAR_PAIR = 2

    /** APK `CMDID_FACTORY_RESET`: factory reset. Payload `[0]`. */
    const val FACTORY_RESET = 3

    /** APK `CMDID_MUSICACTION`, OpenQCY "music control": transport control `[action]`.
     * Actions come from [MusicAction]: 1 play, 2 pause/off, 3 previous, 4 next. */
    const val MUSIC_ACTION = 4

    /** APK `CMDID_LIGHT`: flashlight / case LED flash `[0|1]`. */
    const val LIGHT = 5

    /**
     * APK `CMDID_RUER` 人耳检测, OpenQCY `InEarDetectionOpcode`: in-ear detection toggle.
     * Write `[1=on, 2=off]` (`RuerDataBean.getRuerCMD`); report `[0]==1` means on.
     */
    const val IN_EAR_DETECTION = 6

    /** APK `CMDID_NOISE`: noise cancellation level. Read `[0xFF]`, report one level byte. */
    const val NOISE = 7

    /**
     * APK `CMDID_VOICE`, OpenQCY volume: ear volume.
     * Report `[left, right, max]`; write `VolumeDataBean.getVoiceCMD(left, right)` =
     * `[left, right, 0]`.
     */
    const val VOLUME = 8

    /**
     * APK `CMDID_DIYANSHI` 低延迟, OpenQCY `SetGameMode`: game / low-latency mode toggle.
     * Write `[1=on, 2=off]` on most firmware (`DiyanshiDataBean.getDiyanshiCMD`),
     * `[1|0]` on some A001 panels. HyperQCY previously called this [JIELI_GAME_MODE].
     */
    const val GAME_MODE = 9

    /** Deprecated name for [GAME_MODE]; kept because JieLi firmware routes the toggle
     * through this id on the RCSP CUSTOM opcode. */
    const val JIELI_GAME_MODE = GAME_MODE

    /**
     * APK `CMDID_JIANTING` 监听: monitor / transparency toggle.
     * Write `[1=on, 2=off]` (Diyanshi-style), report `[0]==1` means on.
     */
    const val MONITOR = 10

    /**
     * APK `CMDID_NOISEMODE`: simple 1-byte noise mode setter.
     * `NoiseDataBean.getNoiseModeCMD(b)` = `[b]`; the byte is DEVICE-PANEL-DEFINED
     * (`ControlerPanl.ANCSenceSeted` startCMD + offset). HyperQCY uses the A001 default
     * numbering — 0 = off, 1 = ANC, 3 = transparency — and treats 2 as off-or-transparency.
     */
    const val NOISE_MODE = 12

    /** APK `CMDID_TESTMODE`: factory test mode toggle `[1=on, 2=off]` (`TestModeDataBean`). */
    const val TEST_MODE = 13

    /** APK `CMDID_SLEEPMODE`, OpenQCY `SetSleepMode`: sleep mode toggle `[1=on, 2=off]`. */
    const val SLEEP_MODE = 16

    /**
     * APK `CMDID_COMPACTNESS`: eartip fit / compactness test.
     * Write `[left?1:2, right?1:2]`; report `[status, leftResult, rightResult]`
     * (`CompactnessDataBean`).
     */
    const val COMPACTNESS = 17

    /** APK `CMDID_LEDMODE`: LED mode id, one byte (`LEDModeDataBean`). */
    const val LED_MODE = 18

    /**
     * APK `CMDID_POWERMANAGER`, OpenQCY `SetAutoPowerOff`: auto power-off.
     * Write `PowerManagerDataBean.getPowerCMD(minutes)` = `[lo, hi, 0, 0]` (u16 LE
     * minutes, `0xFFFF` = never); report `[powerTime u16 LE, curTime u16 LE]`.
     */
    const val AUTO_POWER_OFF = 20

    /**
     * APK `CMDID_BALANCE`: stereo balance. Write `[value]`, report one byte.
     * The byte is a percentage: 0 = full left, 50 = centre, 100 = full right
     * (`EQInfoFragment` passes 0..100 and resets to 50; see [Balance]).
     */
    const val BALANCE = 22

    /**
     * APK `CMDID_ANCSETTING`, OpenQCY noise control: full ANC state
     * `[mode, subScene, noiseValue]` — `ANCSettingDataBean.getANCSettingCMD`.
     * See [AncSetting] / [AncScene].
     */
    const val ANC_SETTING = 23

    /** APK `CMDID_PAIRNAME`: Bluetooth pair name. Write UTF-8 bytes, report UTF-8
     * until NUL (`PairnameDataBean`). */
    const val PAIR_NAME = 24

    /** APK `CMDID_VOICENAME`: voice / prompt language name, UTF-8 until NUL. */
    const val VOICE_NAME = 25

    /**
     * APK `CMDID_TONEVOLUME`, OpenQCY `SetPromptVolume`: prompt (tone) volume.
     * Write `[current]`; report `[current, max]` — hardware transcript `FF041D02040F`
     * is current 4 / max 15 (`ToneVolumeDataBean`).
     */
    const val TONE_VOLUME = 29

    /** APK `CMDID_TAKEPHOTO`: camera shutter action. */
    const val TAKE_PHOTO = 30

    /**
     * APK `CMDID_STANDBY`: power-off delay after a disconnect. Payload `[minutes u16 LE]`
     * (`0xFFFF` = never); the H3S panel names it "power off after disconnect" and offers
     * 5/10/30/60 minutes. See [DisconnectPowerOff].
     */
    const val STANDBY = 31

    /**
     * APK `CMDID_MULTIEQ`: v1 multi-band EQ.
     * `EQParamListBean` stride 6: `[presetIndex, masterGain u16 LE /100,
     * then bands of freq u16 LE + gain i16 LE /100]`.
     */
    const val EQ = 32

    /**
     * APK `CMDID_MULTIEQ2`, OpenQCY `QcyEqualizerState.ParseV2` (opcode 0x22): v2
     * parametric EQ. Stride 7: `[presetIndex, masterGain i16 LE /100, then bands of
     * freq u16 LE, gain i16 LE /100, Q u16 LE /100, type u8]`.
     */
    const val EQ_PARAMS = 34

    /** APK `CMDID_LDAC`, OpenQCY `SetLdac`: LDAC toggle `[1=on, 2=off]`. */
    const val LDAC = 35

    /** APK `CMDID_MOREDEVICE`, OpenQCY `SetMultipoint`: multipoint toggle `[1=on, 2=off]`. */
    const val MORE_DEVICE = 36

    /** APK `CMDID_AEQ`: adaptive EQ. */
    const val AEQ = 39

    /** APK `CMDID_ANC_RESULT`: ANC calibration result. */
    const val ANC_RESULT = 40

    /** APK `CMDID_ANC_WEAR`: ANC wear-state report. */
    const val ANC_WEAR = 41

    /**
     * OpenQCY `SetWindDetection` (0x2A): wind-noise detection toggle `[1=on, 2=off]`.
     *
     * NOT a QCY command id — `DataBean.CMDID_*` has no entry at 42. It exists only
     * because OpenQCY sends it and some hardware answers. Do not treat a report here
     * as proof the headset is a QCY model, and do not add it to tables of official ids.
     */
    const val WIND_DETECTION = 42

    /**
     * APK `CMDID_KEYFUN`, OpenQCY 0x2B: touch / button function map.
     * `KeyFuncDataBean` pairs `[key, fun]`; write emits size*2 bytes of `[key][fun]`.
     */
    const val KEY_FUNCTION = 43

    /**
     * APK `CMDID_PEIDAI` 佩戴, OpenQCY `WearingDetectionOpcode`: wear detection.
     * `PeidaiDataBean.getCMDBytes(enable, musicIndex, ancIndex[, toneEnable])` =
     * `[0|1, music, anc(, tone)]`; report parses 3 or 4 bytes.
     */
    const val WEARING_DETECTION = 44

    /** APK `CMDID_SPACE_AUDIO`: spatial audio. */
    const val SPACE_AUDIO = 45

    /** APK `CMDID_MUSIC_MODE`: music / sound mode, one byte (`EQInfoFragment` panel). */
    const val MUSIC_MODE = 46

    /** APK `CMDID_BATTERY`, OpenQCY 0x2F: battery push (also char `0008` unframed). */
    const val BATTERY = 47

    /**
     * APK `CMDID_VERSION`, OpenQCY 0x30: firmware version.
     * `VersionDataBean` 6 bytes: left x.y.z from `[0..2]`, right from `[3..5]`.
     * Also readable from [QcyUuids.VERSION].
     */
    const val VERSION = 48

    /** APK `CMDID_ENV_ADAPTATION`: environment adaptation, one byte. */
    const val ENV_ADAPTATION = 50

    /** APK `CMDID_TWS_ENABLE`: TWS enable. */
    const val TWS_ENABLE = 52

    /** APK `CMDID_LED_SWITCH`: case/earbud LED on/off `[0|1]`. */
    const val LED_SWITCH = 53

    /**
     * APK `CMDID_LED_EFFECT`: LED effect.
     * `LEDEffectDataBean` report `[speed, bright, effectIndex, RGB triples…]`;
     * write `getLEDEffectCMD(speed, bright, effect, colors…)` =
     * `[speed, bright, effect, RGB…]`.
     */
    const val LED_EFFECT = 54

    /** APK `CMDID_PLAY_MODE`: play mode (repeat / shuffle), one byte. */
    const val PLAY_MODE = 55

    /** APK `CMDID_FOCUS_MODE`: focus mode, one byte. */
    const val FOCUS_MODE = 57

    /**
     * APK `CMDID_MUSIC_STATE`: `MusicStatusDataBean` — musicID u32 LE `[0..3]`,
     * isPlaying `[4]==1`, playMode `[5]`.
     */
    const val MUSIC_STATE = 58

    /** APK `CMDID_MUSIC_INFO`: track info (`MusicFileBeanList`). */
    const val MUSIC_INFO = 59

    /** APK `CMDID_TONE_PLAY`: play a prompt tone. */
    const val TONE_PLAY = 61

    /**
     * APK `CMDID_SYNC_TIME`: clock sync, 7 bytes
     * `[yy, mm, dd, hh, min, sec, weekdayBitmask]`.
     */
    const val SYNC_TIME = 62

    /** APK `CMDID_ALARM`: alarm list (`AlarmDataBean` add/edit/delete ops). */
    const val ALARM = 63

    /**
     * APK `CMDID_AI`: AI feature. `DataBean` has no dedicated bean for it, so it falls
     * through to `SingleDataBean` — this is the command the panel-driven single-value
     * picker (type 117, `AIPickingActivity`) reads and writes. See [SingleValuePicker].
     */
    const val AI = 67

    /** APK `CMDID_MAXEQ_COUNT`: max EQ band count, one byte. */
    const val MAXEQ_COUNT = 68

    /** APK `CMDID_CUSTOM_EQ_TEST`: custom EQ test. */
    const val CUSTOM_EQ_TEST = 69

    /** APK `CMDID_MULTIEQ_LEFT`: per-ear EQ (left), v2 stride like [EQ_PARAMS]. */
    const val MULTIEQ_LEFT = 70

    /** APK `CMDID_MULTIEQ_RIGHT`: per-ear EQ (right), v2 stride like [EQ_PARAMS]. */
    const val MULTIEQ_RIGHT = 71

    /** APK `CMDID_INEAR_SENSITIVITY`: in-ear detection sensitivity, one byte. */
    const val INEAR_SENSITIVITY = 72

    /**
     * APK `CMDID_GAME_CONFIG`: game mode config blob `[enabled?1:0, tipEnabled?1:0]`
     * (`GameModeConfigActivity`, panel type 112). Both bytes are live toggles — see
     * [GameConfig]. OpenQCY instead queries [GAME_MODE] for game state; both are kept:
     * [GAME_MODE] is the simple toggle, this is the APK config blob.
     */
    const val GAME_CONFIG = 74

    /** APK `CMDID_PHONE_INFO`: phone info pushed to headset (`PairPhoneBeanList`). */
    const val PHONE_INFO = 77

    /** APK `CMDID_PHONE_STATUS`: phone status (call state etc., `PhoneStatusBean`). */
    const val PHONE_STATUS = 79

    /**
     * APK `CMDID_HEAD_ACTION`: head-gesture **master enable**, a single value
     * (`setSingleValue(mac, 80, 1|0)` / `SingleDataBean`) — **not** a pair map.
     * The action map lives on [SENSOR_CONFIG]. See [SettingsCommands.headActionEnable].
     */
    const val HEAD_ACTION = 80

    /**
     * APK `CMDID_SENSOR_CONFIG`: head-gesture action map, `[eventID][funCmd]` pairs
     * (`SensorFuncDataBean`) — same codec as [KEY_FUNCTION]. The APK writes **one pair
     * per change** via `setHeadAction`; see [SettingsCommands.headAction].
     */
    const val SENSOR_CONFIG = 81

    /** APK `CMDID_SENSOR_TEST`: sensor self-test. */
    const val SENSOR_TEST = 82

    /** APK `CMDID_AI_ANC`: AI ANC state (`AIANCSettingDataBean`). */
    const val AI_ANC = 84

    /** APK `CMDID_AI_ANC_CFG`: AI ANC config list (`AIANCConfigDataBean`). */
    const val AI_ANC_CFG = 85

    /** APK `CMDID_AI_ANC_CFG2`: AI ANC config list v2 (`AIANCConfigDataBean`). */
    const val AI_ANC_CFG2 = 86

    /** APK `CMDID_HEAR_HEALTH`: hearing health. Report is 4 bytes (`SingleDataBean`
     * packs them into one integer). */
    const val HEAR_HEALTH = 88

    /** APK `CMDID_AI_ANC_PREVIEW`: AI ANC preview. */
    const val AI_ANC_PREVIEW = 90

    /** APK `CMDID_SPACE_AUDIO_MODE`: spatial audio mode, one byte. */
    const val SPACE_AUDIO_MODE = 91

    /**
     * APK `CMDID_REQUESTDATA` (`0xFE` = -2 as a signed byte), OpenQCY `Request`:
     * ask the device to push command `i`. Payload `[i]`.
     */
    const val REQUEST_DATA = 0xFE

    /**
     * Commands [QcySession] asks for on refresh / [QcySession.requestAll], in the order
     * OpenQCY-Desktop `RefreshAsync` uses, followed by the A001-specific ones. A headset
     * only answers the ids it supports; unanswered ids leave the matching state null.
     */
    val REFRESH_COMMANDS: List<Int> = listOf(
        WEARING_DETECTION,
        IN_EAR_DETECTION,
        ANC_SETTING,
        GAME_MODE,
        SLEEP_MODE,
        LDAC,
        MORE_DEVICE,
        WIND_DETECTION,
        TONE_VOLUME,
        AUTO_POWER_OFF,
        STANDBY,
        BATTERY,
        VERSION,
        EQ_PARAMS,
        MULTIEQ_LEFT,
        MULTIEQ_RIGHT,
        GAME_CONFIG,
        KEY_FUNCTION,
        // A001-specific extras.
        NOISE,
        NOISE_MODE,
        VOLUME,
        BALANCE,
        PAIR_NAME,
        LED_EFFECT,
        LED_SWITCH,
        MUSIC_STATE,
        MONITOR,
        TEST_MODE,
        COMPACTNESS,
        ALARM,
        PHONE_INFO,
        SPACE_AUDIO,
        SPACE_AUDIO_MODE,
        MUSIC_MODE,
        ENV_ADAPTATION,
        FOCUS_MODE,
        HEAR_HEALTH,
        INEAR_SENSITIVITY,
        SENSOR_CONFIG,
        HEAD_ACTION,
        AI_ANC,
        AI_ANC_CFG,
        AI_ANC_CFG2,
        PLAY_MODE,
        MAXEQ_COUNT,
        // `SingleDataBean` command behind the panel type-117 picker.
        AI,
    )
}