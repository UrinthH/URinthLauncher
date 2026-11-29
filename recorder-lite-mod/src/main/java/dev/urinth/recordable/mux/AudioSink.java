package dev.urinth.recordable.mux;

import java.io.IOException;

/** Where encoded sound (AAC frames) goes: the MP4 file of a recording, the replay buffer, or both. */
public interface AudioSink {
    /** Announces a sound track with the given sample rate and channel count. */
    void enableAudio(int sampleRate, int channels);

    /** The AAC "AudioSpecificConfig" of the track. */
    void setAudioConfig(byte[] asc);

    /**
     * Adds one AAC frame (no header).
     *
     * @param ptsUs time of the frame's first sample on the same clock as the video, in microseconds
     * @return false if the frame was not used
     */
    boolean writeAudio(byte[] data, int off, int len, long ptsUs) throws IOException;
}
