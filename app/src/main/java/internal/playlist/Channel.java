package internal.playlist;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import android.os.Parcel;
import android.os.Parcelable;

/** A live channel or a playlist containing channels. */
public class Channel implements Parcelable {
    public static final String EXTRA_CHANNEL = "net.yonsm.televe.CHANNEL";
    public static final int NO_ORDER = Integer.MAX_VALUE;

    public String id = "";
    public String title = "";
    public String url = "";
    public String baseUrl = "";
    public int order = NO_ORDER;
    public long number = -1;
    public static class Stream {
        public final String url;
        public final String userAgent;
        public final String referer;

        public Stream(String url, String userAgent, String referer) {
            this.url = url != null ? url : "";
            this.userAgent = userAgent != null ? userAgent : "";
            this.referer = referer != null ? referer : "";
        }
    }

    public boolean playlist;
    public boolean playlistSource;
    public String group = "";
    public String userAgent = "";
    public String referer = "";
    public final ArrayList<Stream> streams = new ArrayList<>();

    public Channel() {}

    public Channel(DataInput in) throws IOException {
        id = in.readUTF();
        title = in.readUTF();
        url = in.readUTF();
        order = in.readInt();
        number = in.readLong();
        playlist = in.readBoolean();
        playlistSource = in.readBoolean();
        group = in.readUTF();
        userAgent = in.readUTF();
        referer = in.readUTF();
        int count = in.readInt();
        if (count > 0 && count <= 100) {
            for (int i = 0; i < count; i++) {
                streams.add(new Stream(in.readUTF(), in.readUTF(), in.readUTF()));
            }
        }
    }

    public static Channel fromUrl(String url) {
        Channel channel = new Channel();
        channel.id = channel.url = url;
        channel.title = url;
        return channel;
    }

    public void writeTo(DataOutput out) throws IOException {
        writeUTF(id, out);
        writeUTF(title, out);
        writeUTF(url, out);
        out.writeInt(order);
        out.writeLong(number);
        out.writeBoolean(playlist);
        out.writeBoolean(playlistSource);
        writeUTF(group, out);
        writeUTF(userAgent, out);
        writeUTF(referer, out);
        out.writeInt(streams.size());
        for (Stream stream : streams) {
            writeUTF(stream.url, out);
            writeUTF(stream.userAgent, out);
            writeUTF(stream.referer, out);
        }
    }

    public int streamCount() {
        return Math.max(1, streams.size());
    }

    public int currentStreamIndex() {
        for (int i = 0; i < streams.size(); i++) {
            if (Objects.equals(streams.get(i).url, url)) return i;
        }
        return 0;
    }

    public void addStream(String streamUrl, String streamUserAgent, String streamReferer) {
        if (isEmpty(streamUrl)) return;
        if (streams.isEmpty() && !isEmpty(url)) {
            streams.add(new Stream(url, userAgent, referer));
        }
        for (Stream existing : streams) {
            if (Objects.equals(existing.url, streamUrl)) return;
        }
        streams.add(new Stream(streamUrl, streamUserAgent, streamReferer));
    }

    public boolean selectStream(int index) {
        if (index < 0 || index >= streams.size()) return false;
        Stream stream = streams.get(index);
        url = stream.url;
        userAgent = stream.userAgent;
        referer = stream.referer;
        return true;
    }

    public boolean nextStream() {
        if (streams.size() <= 1) return false;
        return selectStream((currentStreamIndex() + 1) % streams.size());
    }

    public boolean selectStreamByUrl(String target) {
        if (isEmpty(target)) return false;
        for (int i = 0; i < streams.size(); i++) {
            if (Objects.equals(streams.get(i).url, target)) return selectStream(i);
        }
        return false;
    }

    public String primaryUrl() {
        return streams.isEmpty() ? url : streams.get(0).url;
    }

    public boolean hasUrl(String target) {
        if (isEmpty(target)) return false;
        if (Objects.equals(url, target)) return true;
        for (Stream stream : streams) {
            if (Objects.equals(stream.url, target)) return true;
        }
        return false;
    }

    public Map<String, String> headers() {
        if (isEmpty(userAgent) && isEmpty(referer)) return null;
        HashMap<String, String> map = new HashMap<>(2);
        if (!isEmpty(userAgent)) map.put("User-Agent", userAgent);
        if (!isEmpty(referer)) map.put("Referer", referer);
        return map;
    }

    public static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    /** Removes a shared leading prefix (at least two characters) from a title. */
    public static String trimPrefix(String title, String prefix) {
        if (isEmpty(title) || isEmpty(prefix)) return title;
        int length = 0, max = Math.min(prefix.length(), title.length());
        while (length < max && prefix.charAt(length) == title.charAt(length)) length++;
        if (length < 2) return title;
        String rest = title.substring(length).replaceFirst("^[\\s\\-–—·|:：]+", "").trim();
        return rest.isEmpty() ? title : rest;
    }

    public static boolean equals(Object left, Object right) {
        return Objects.equals(left, right);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Channel)) return false;
        Channel channel = (Channel) other;
        return playlist == channel.playlist && Objects.equals(id, channel.id)
                && Objects.equals(url, channel.url) && (!playlist || Objects.equals(baseUrl, channel.baseUrl));
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, url, playlist, playlist ? baseUrl : null);
    }

    public boolean equalsContent(Channel other) {
        return equals(other) && order == other.order && number == other.number && Objects.equals(title, other.title)
                && playlistSource == other.playlistSource && Objects.equals(group, other.group)
                && Objects.equals(userAgent, other.userAgent) && Objects.equals(referer, other.referer)
                && streams.size() == other.streams.size() && Objects.equals(baseUrl, other.baseUrl);
    }

    private static void writeUTF(String value, DataOutput out) throws IOException {
        out.writeUTF(value != null ? value : "");
    }

    private Channel(Parcel in) {
        id = Objects.toString(in.readString(), "");
        title = Objects.toString(in.readString(), "");
        url = Objects.toString(in.readString(), "");
        order = in.readInt();
        number = in.readLong();
        playlist = in.readByte() != 0;
        playlistSource = in.readByte() != 0;
        group = Objects.toString(in.readString(), "");
        userAgent = Objects.toString(in.readString(), "");
        referer = Objects.toString(in.readString(), "");
        baseUrl = Objects.toString(in.readString(), "");
        int count = in.readInt();
        for (int i = 0; i < count; i++) {
            streams.add(new Stream(in.readString(), in.readString(), in.readString()));
        }
    }

    @Override
    public int describeContents() { return 0; }

    @Override
    public void writeToParcel(Parcel out, int flags) {
        out.writeString(id);
        out.writeString(title);
        out.writeString(url);
        out.writeInt(order);
        out.writeLong(number);
        out.writeByte(playlist ? (byte) 1 : 0);
        out.writeByte(playlistSource ? (byte) 1 : 0);
        out.writeString(group);
        out.writeString(userAgent);
        out.writeString(referer);
        out.writeString(baseUrl);
        out.writeInt(streams.size());
        for (Stream stream : streams) {
            out.writeString(stream.url);
            out.writeString(stream.userAgent);
            out.writeString(stream.referer);
        }
    }

    public static final Creator<Channel> CREATOR = new Creator<Channel>() {
        @Override
        public Channel createFromParcel(Parcel in) { return new Channel(in); }
        @Override
        public Channel[] newArray(int size) { return new Channel[size]; }
    };
}
