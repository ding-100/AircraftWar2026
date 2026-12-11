package edu.hitsz.aircraftwar;

import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ListView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.net.Json;
import edu.hitsz.aircraftwar.net.NetworkConfig;
import edu.hitsz.aircraftwar.net.ScoreSubmission;
import edu.hitsz.aircraftwar.rank.RankDao;
import edu.hitsz.aircraftwar.rank.RankEntry;
import edu.hitsz.aircraftwar.rank.SQLiteRankDao;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class CloudRankActivityTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private ServerSocket server;
    private Socket pending;
    private CloudRankActivity activity;
    private String roundId;

    @Before
    public void openCloudRanking() throws Exception {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress("127.0.0.1", NetworkConfig.RANK_PORT));
        server.setSoTimeout(5000);
        Intent intent = CloudRankActivity.createIntent(instrumentation.getTargetContext(), "127.0.0.1");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity = (CloudRankActivity) instrumentation.startActivitySync(intent);
    }

    @After
    public void closeScreenAndServer() throws Exception {
        if (activity != null) {
            instrumentation.runOnMainSync(activity::finish);
            instrumentation.waitForIdleSync();
        }
        if (pending != null) {
            pending.close();
        }
        if (server != null) {
            server.close();
        }
        if (roundId != null) {
            RankDao dao = SQLiteRankDao.getInstance(instrumentation.getTargetContext());
            for (RankEntry entry : dao.list(Difficulty.EASY)) {
                if (roundId.equals(entry.roundId())) {
                    dao.delete(entry.id());
                }
            }
        }
    }

    @Test
    public void loadingDisablesActionsAndSwitchingDifficultyShowsTheNewEmptyBoard() throws Exception {
        HttpRequest first = receiveRequest();
        assertEquals("GET /api/ranks?difficulty=EASY HTTP/1.1", first.line());
        assertBusy(true);
        assertStatus(R.string.cloud_loading, false);
        respond(200, "[{\"id\":1,\"name\":\"Pilot\",\"score\":70,\"playedAt\":1}]");
        waitFor(() -> list().getAdapter().getCount() == 1);
        assertBusy(false);

        click(R.id.rank_hard);
        assertEquals("GET /api/ranks?difficulty=HARD HTTP/1.1", receiveRequest().line());
        assertBusy(true);
        respond(200, "[]");
        waitFor(() -> status().getText().toString().equals(activity.getString(R.string.cloud_empty)));
        instrumentation.runOnMainSync(() -> {
            assertEquals(0, list().getAdapter().getCount());
            assertTrue(activity.findViewById(R.id.rank_hard).isSelected());
        });
        assertBusy(false);
    }

    @Test
    public void failedLoadingOffersRetryAndSuccessClearsTheRetryAction() throws Exception {
        receiveRequest();
        respond(500, "{}");
        waitFor(() -> status().isClickable());
        assertStatus(R.string.cloud_load_failed, true);
        assertBusy(false);

        click(R.id.rank_status);
        receiveRequest();
        assertStatus(R.string.cloud_loading, false);
        assertBusy(true);
        respond(200, "[]");
        waitFor(() -> status().getText().toString().equals(activity.getString(R.string.cloud_empty)));
        assertStatus(R.string.cloud_empty, false);
        assertBusy(false);
    }

    @Test
    public void successfulUploadStartsAFreshQueryAndKeepsActionsDisabledUntilItFinishes() throws Exception {
        finishInitialLoading();
        HttpRequest upload = chooseLocalScore();
        assertEquals("POST /api/ranks HTTP/1.1", upload.line());
        ScoreSubmission score = Json.decode(upload.body(), ScoreSubmission.class);
        assertEquals(roundId, score.roundId());
        assertEquals("EASY", score.difficulty());
        assertEquals(Integer.valueOf(70), score.score());
        assertBusy(true);
        respond(201, "{\"created\":true}");

        assertEquals("GET /api/ranks?difficulty=EASY HTTP/1.1", receiveRequest().line());
        assertBusy(true);
        respond(200, "[{\"id\":1,\"name\":\"RefactorPilot\",\"score\":70,\"playedAt\":1}]");
        waitFor(() -> list().getAdapter().getCount() == 1);
        assertBusy(false);
    }

    @Test
    public void failedUploadRestoresActionsAndKeepsTheCurrentBoard() throws Exception {
        receiveRequest();
        respond(200, "[{\"id\":9,\"name\":\"ExistingPilot\",\"score\":90,\"playedAt\":1}]");
        waitFor(() -> list().getAdapter().getCount() == 1);
        chooseLocalScore();
        respond(500, "{}");
        waitFor(() -> activity.findViewById(R.id.rank_add).isEnabled());
        assertBusy(false);
        assertStatus(R.string.cloud_empty, false);
        instrumentation.runOnMainSync(() -> {
            assertEquals(1, list().getAdapter().getCount());
            RankEntry entry = (RankEntry) list().getAdapter().getItem(0);
            assertEquals("ExistingPilot", entry.name());
            assertEquals(90, entry.score());
        });
    }

    private void finishInitialLoading() throws Exception {
        receiveRequest();
        respond(200, "[]");
        waitFor(() -> activity.findViewById(R.id.rank_add).isEnabled());
    }

    private HttpRequest chooseLocalScore() throws Exception {
        roundId = UUID.randomUUID().toString();
        SQLiteRankDao.getInstance(instrumentation.getTargetContext())
                .save(Difficulty.EASY, roundId, "RefactorPilot", 70, 1);
        click(R.id.rank_add);
        String choice = activity.getString(R.string.cloud_score_item, "RefactorPilot", 70);
        long deadline = SystemClock.uptimeMillis() + 5000;
        while (SystemClock.uptimeMillis() < deadline) {
            AccessibilityNodeInfo root = instrumentation.getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(choice)) {
                    // 列表项的文字节点不一定声明点击动作，直接在其屏幕范围内点选。
                    Rect bounds = new Rect();
                    node.getBoundsInScreen(bounds);
                    long time = SystemClock.uptimeMillis();
                    MotionEvent down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN,
                            bounds.exactCenterX(), bounds.exactCenterY(), 0);
                    MotionEvent up = MotionEvent.obtain(time, time + 20, MotionEvent.ACTION_UP,
                            bounds.exactCenterX(), bounds.exactCenterY(), 0);
                    instrumentation.sendPointerSync(down);
                    instrumentation.sendPointerSync(up);
                    down.recycle();
                    up.recycle();
                    return receiveRequest();
                }
            }
            SystemClock.sleep(20);
        }
        throw new AssertionError("Expected a selectable local score");
    }

    private HttpRequest receiveRequest() throws Exception {
        pending = server.accept();
        pending.setSoTimeout(5000);
        BufferedReader input = new BufferedReader(new InputStreamReader(
                pending.getInputStream(), StandardCharsets.UTF_8));
        String line = input.readLine();
        assertNotNull(line);
        int length = 0;
        String header;
        while ((header = input.readLine()) != null && !header.isEmpty()) {
            if (header.regionMatches(true, 0, "Content-Length:", 0, 15)) {
                length = Integer.parseInt(header.substring(15).trim());
            }
        }
        // 本测试的上传数据使用 ASCII 字符，因此正文的字节数与字符数相同。
        char[] body = new char[length];
        int offset = 0;
        while (offset < length) {
            int count = input.read(body, offset, length - offset);
            assertTrue("Expected the complete request body", count > 0);
            offset += count;
        }
        return new HttpRequest(line, new String(body));
    }

    private void respond(int code, String json) throws Exception {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 " + code + " Test\r\nContent-Type: application/json\r\n"
                + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
        pending.getOutputStream().write(headers.getBytes(StandardCharsets.UTF_8));
        pending.getOutputStream().write(body);
        pending.getOutputStream().flush();
        pending.close();
    }

    private void assertBusy(boolean expected) {
        instrumentation.runOnMainSync(() -> {
            for (int id : new int[]{R.id.rank_refresh, R.id.rank_add, R.id.rank_status,
                    R.id.rank_easy, R.id.rank_normal, R.id.rank_hard}) {
                assertEquals(!expected, activity.findViewById(id).isEnabled());
            }
        });
    }

    private void assertStatus(int message, boolean canRetry) {
        instrumentation.runOnMainSync(() -> {
            assertEquals(activity.getString(message), status().getText().toString());
            assertEquals(canRetry, status().isClickable());
        });
    }

    private void click(int id) {
        instrumentation.runOnMainSync(() -> activity.findViewById(id).performClick());
    }

    private ListView list() {
        return activity.findViewById(R.id.rank_list);
    }

    private TextView status() {
        return activity.findViewById(R.id.rank_status);
    }

    private void waitFor(BooleanSupplier condition) {
        long deadline = SystemClock.uptimeMillis() + 5000;
        boolean[] satisfied = {false};
        while (!satisfied[0] && SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync(() -> satisfied[0] = condition.getAsBoolean());
            if (!satisfied[0]) {
                SystemClock.sleep(20);
            }
        }
        assertTrue("Expected the cloud ranking to complete its UI update", satisfied[0]);
    }

    private record HttpRequest(String line, String body) {
    }
}
