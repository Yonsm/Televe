package internal.playlist;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Persists user-favorited channels locally. */
public class FavoriteStore {
    private static final String TAG = "FavoriteStore";
    private static final int STORE_MAGIC = 0x46415631;
    private final AtomicFile file;
    private final ArrayList<Channel> items = new ArrayList<>();
    private final HashSet<String> urls = new HashSet<>();

    public FavoriteStore(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "favorites"));
        load();
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public boolean contains(Channel channel) {
        if (channel == null) return false;
        if (!Channel.isEmpty(channel.url) && urls.contains(channel.url)) return true;
        for (Channel.Stream stream : channel.streams) {
            if (!Channel.isEmpty(stream.url) && urls.contains(stream.url)) return true;
        }
        return false;
    }

    public boolean toggle(Channel channel) {
        if (channel == null || Channel.isEmpty(channel.url)) return false;
        if (contains(channel)) {
            for (int i = items.size() - 1; i >= 0; i--) {
                if (matches(items.get(i), channel)) items.remove(i);
            }
            rebuildIndex();
            save();
            return false;
        }
        Channel copy = copyOf(channel, items.size() + 1);
        items.add(copy);
        index(copy);
        save();
        return true;
    }

    public List<Channel> list() {
        List<Channel> result = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            result.add(copyOf(items.get(i), i + 1));
        }
        return result;
    }

    private static boolean matches(Channel stored, Channel target) {
        if (stored.hasUrl(target.url)) return true;
        for (Channel.Stream stream : target.streams) {
            if (stored.hasUrl(stream.url)) return true;
        }
        return false;
    }

    private void rebuildIndex() {
        urls.clear();
        for (Channel item : items) index(item);
    }

    private void index(Channel channel) {
        if (!Channel.isEmpty(channel.url)) urls.add(channel.url);
        for (Channel.Stream stream : channel.streams) {
            if (!Channel.isEmpty(stream.url)) urls.add(stream.url);
        }
    }

    private static Channel copyOf(Channel source, int number) {
        Channel copy = new Channel();
        copy.id = source.id;
        copy.title = source.title;
        copy.url = source.url;
        copy.userAgent = source.userAgent;
        copy.referer = source.referer;
        copy.streams.addAll(source.streams);
        copy.order = number;
        copy.number = number;
        return copy;
    }

    private void load() {
        items.clear();
        urls.clear();
        try (DataInputStream input = new DataInputStream(file.openRead())) {
            if (input.readInt() != STORE_MAGIC) return;
            int count = input.readInt();
            if (count < 0 || count > 10000) return;
            for (int i = 0; i < count; i++) {
                Channel channel = new Channel(input);
                if (!Channel.isEmpty(channel.url) && !contains(channel)) {
                    items.add(channel);
                    index(channel);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            DataOutputStream output = new DataOutputStream(stream);
            output.writeInt(STORE_MAGIC);
            output.writeInt(items.size());
            for (Channel channel : items) channel.writeTo(output);
            output.flush();
            file.finishWrite(stream);
        } catch (Exception error) {
            if (stream != null) file.failWrite(stream);
            Log.w(TAG, "Cannot save favorites", error);
        }
    }
}
