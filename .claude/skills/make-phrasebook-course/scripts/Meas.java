import javazoom.jl.decoder.*;
import java.io.*;
import java.nio.file.*;
public class Meas {
  public static void main(String[] a) throws Exception {
    // args: files...; prints: file rms_dbfs(speech frames) peak_dbfs
    for (String f : a) {
      Bitstream bs = new Bitstream(new BufferedInputStream(new FileInputStream(f)));
      Decoder d = new Decoder();
      double sum = 0; long n = 0; int peak = 0; double sumLoud = 0; long nLoud = 0;
      java.util.ArrayList<short[]> frames = new java.util.ArrayList<>();
      Header h;
      while ((h = bs.readFrame()) != null) {
        SampleBuffer sb = (SampleBuffer) d.decodeFrame(h, bs);
        short[] s = java.util.Arrays.copyOf(sb.getBuffer(), sb.getBufferLength());
        frames.add(s); bs.closeFrame();
      }
      for (short[] s : frames) {
        double e = 0; for (short v : s) { e += (double) v * v; peak = Math.max(peak, Math.abs(v)); }
        double r = Math.sqrt(e / Math.max(1, s.length));
        if (r > 300) { sumLoud += e; nLoud += s.length; }   // frames that carry speech, not pauses
      }
      double rms = Math.sqrt(sumLoud / Math.max(1, nLoud));
      System.out.printf("%s %.2f %.2f%n", f, 20 * Math.log10(rms / 32768.0), 20 * Math.log10(peak / 32768.0));
    }
  }
}
