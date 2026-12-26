package com.arflix.tv.player.dvmkv;

import static java.lang.Math.max;
import static java.lang.Math.min;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.ParserException;
import androidx.media3.extractor.ExtractorInput;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * ARVIO: one unpacked sample of a zlib-compressed track (ContentCompAlgo 0), readable like the file
 * itself, so that the code writing the samples of all codecs needs no changes. Reuses its buffers.
 */
/* package */ final class ZlibSampleInput implements ExtractorInput {

  /** No real sample comes near this; a damaged one must not use up the memory. */
  private static final int MAX_SAMPLE_SIZE = 32 * 1024 * 1024;

  @Nullable private Inflater inflater;
  private byte[] compressed = new byte[0];
  private byte[] data = new byte[4 * 1024];
  private int size;
  private int position;
  private int peekPosition;

  /**
   * Reads a compressed sample from {@code input} and unpacks it. If {@code input} throws, nothing was
   * consumed and the call can be repeated.
   *
   * @return The size of the unpacked sample.
   */
  int load(ExtractorInput input, int compressedSize) throws IOException {
    size = 0;
    position = 0;
    peekPosition = 0;
    if (compressedSize < 0 || compressedSize > MAX_SAMPLE_SIZE) {
      throw malformed("Invalid compressed sample size: " + compressedSize, /* cause= */ null);
    }
    if (compressed.length < compressedSize) {
      compressed = new byte[max(compressedSize, min(MAX_SAMPLE_SIZE, compressed.length * 2))];
    }
    input.readFully(compressed, 0, compressedSize);
    if (compressedSize == 0) {
      return 0;
    }
    if (inflater == null) {
      inflater = new Inflater();
    }
    inflater.reset();
    inflater.setInput(compressed, 0, compressedSize);
    try {
      while (!inflater.finished()) {
        if (size == data.length) {
          if (size >= MAX_SAMPLE_SIZE) {
            throw malformed("Compressed sample is too large", /* cause= */ null);
          }
          data = Arrays.copyOf(data, min(MAX_SAMPLE_SIZE, size * 2));
        }
        int count = inflater.inflate(data, size, data.length - size);
        if (count == 0 && !inflater.finished()) {
          throw malformed("Compressed sample is incomplete", /* cause= */ null);
        }
        size += count;
      }
    } catch (DataFormatException e) {
      throw malformed("Compressed sample is damaged", e);
    }
    return size;
  }

  void release() {
    if (inflater != null) {
      inflater.end();
      inflater = null;
    }
  }

  private static ParserException malformed(String message, @Nullable Throwable cause) {
    return ParserException.createForMalformedContainer(message, cause);
  }

  @Override
  public int read(byte[] buffer, int offset, int length) {
    int count = copy(position, buffer, offset, length);
    if (count != C.RESULT_END_OF_INPUT) {
      moveTo(position + count);
    }
    return count;
  }

  @Override
  public boolean readFully(byte[] target, int offset, int length, boolean allowEndOfInput)
      throws EOFException {
    if (!has(position, length, allowEndOfInput)) {
      return false;
    }
    System.arraycopy(data, position, target, offset, length);
    moveTo(position + length);
    return true;
  }

  @Override
  public void readFully(byte[] target, int offset, int length) throws EOFException {
    readFully(target, offset, length, /* allowEndOfInput= */ false);
  }

  @Override
  public int skip(int length) {
    if (length > 0 && position == size) {
      return C.RESULT_END_OF_INPUT;
    }
    int count = min(length, size - position);
    moveTo(position + count);
    return count;
  }

  @Override
  public boolean skipFully(int length, boolean allowEndOfInput) throws EOFException {
    if (!has(position, length, allowEndOfInput)) {
      return false;
    }
    moveTo(position + length);
    return true;
  }

  @Override
  public void skipFully(int length) throws EOFException {
    skipFully(length, /* allowEndOfInput= */ false);
  }

  @Override
  public int peek(byte[] target, int offset, int length) {
    int count = copy(peekPosition, target, offset, length);
    if (count != C.RESULT_END_OF_INPUT) {
      peekPosition += count;
    }
    return count;
  }

  @Override
  public boolean peekFully(byte[] target, int offset, int length, boolean allowEndOfInput)
      throws EOFException {
    if (!has(peekPosition, length, allowEndOfInput)) {
      return false;
    }
    System.arraycopy(data, peekPosition, target, offset, length);
    peekPosition += length;
    return true;
  }

  @Override
  public void peekFully(byte[] target, int offset, int length) throws EOFException {
    peekFully(target, offset, length, /* allowEndOfInput= */ false);
  }

  @Override
  public boolean advancePeekPosition(int length, boolean allowEndOfInput) throws EOFException {
    if (!has(peekPosition, length, allowEndOfInput)) {
      return false;
    }
    peekPosition += length;
    return true;
  }

  @Override
  public void advancePeekPosition(int length) throws EOFException {
    advancePeekPosition(length, /* allowEndOfInput= */ false);
  }

  @Override
  public void resetPeekPosition() {
    peekPosition = position;
  }

  @Override
  public long getPeekPosition() {
    return peekPosition;
  }

  @Override
  public long getPosition() {
    return position;
  }

  @Override
  public long getLength() {
    return size;
  }

  @Override
  public <E extends Throwable> void setRetryPosition(long position, E e) throws E {
    throw e;
  }

  private void moveTo(int newPosition) {
    position = newPosition;
    peekPosition = newPosition;
  }

  private int copy(int from, byte[] target, int offset, int length) {
    if (length == 0) {
      return 0;
    }
    if (from == size) {
      return C.RESULT_END_OF_INPUT;
    }
    int count = min(length, size - from);
    System.arraycopy(data, from, target, offset, count);
    return count;
  }

  /** Like the file input: false only at a clean end, an exception if the data stops half way. */
  private boolean has(int from, int length, boolean allowEndOfInput) throws EOFException {
    if (length <= size - from) {
      return true;
    }
    if (allowEndOfInput && from == size) {
      return false;
    }
    throw new EOFException();
  }
}
