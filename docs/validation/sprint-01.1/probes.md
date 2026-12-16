# Optional diagnostics

### Reproduce the five failing expectations

The [test-only patch](https://github.com/naveensg47/tradepilot-ai/blob/2df2175c36240e1a04b531f211f781533418efa2/docs/validation/sprint-01-1-probes.patch) contains the five assertions that failed in separate experiments. They are not part of the green default suite. In a clean disposable checkout of PR #113 at `2df2175c36240e1a04b531f211f781533418efa2` with dependencies available, apply it from the repository root. These are expected failures until addressed. The Telegram test uses localhost.

```sh
git apply --check docs/validation/sprint-01-1-probes.patch
git apply docs/validation/sprint-01-1-probes.patch
(cd backend && ./gradlew --offline --continue :modules:risk:test --tests '*PreTradeGateTest' :modules:signal:test --tests '*DailyReviewServiceTest' :modules:notification:test --tests '*TelegramChannelTest')
(cd frontend && npm test -- src/api/http.test.ts)
git apply -R docs/validation/sprint-01-1-probes.patch
```


## Archived diagnostic diff

This copy is included for independent inspection. The commands above use the patch shipped with the original validation checkout.

```diff
--- a/backend/modules/signal/src/test/java/ai/tradepilot/signal/review/DailyReviewServiceTest.java
+++ b/backend/modules/signal/src/test/java/ai/tradepilot/signal/review/DailyReviewServiceTest.java
@@ -264,4 +264,13 @@
       return rows.stream().max(java.util.Comparator.comparing(DailyReview::reviewDate));
     }
   }
+
+  // Isolation diagnostic
+  @Test void previousLessonWithoutOwnerProbe(){
+    when(writer.write(anyString())).thenReturn(new ReviewNotes("test",List.of("OWNER_CANARY"),null,null));
+    service.review(DAY.minusDays(1));
+    var other=new DailyReviewService(scorecard,decisions,writer,reviews,new ReviewSettings(true,IST,true),feedback,(user,from,to)->List.of(),List::of,Clock.fixed(NOW,ZoneOffset.UTC),ExchangeOwner.none());
+    assertThat(other.review(DAY).facts()).doesNotContain("OWNER_CANARY");
+  }
+
 }
--- a/backend/modules/notification/src/test/java/ai/tradepilot/notification/telegram/TelegramChannelTest.java
+++ b/backend/modules/notification/src/test/java/ai/tradepilot/notification/telegram/TelegramChannelTest.java
@@ -32,6 +32,7 @@
   private final AtomicInteger status = new AtomicInteger(200);
   private final AtomicReference<String> answer = new AtomicReference<>("{\"ok\":true}");

+  private final java.util.List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
   @BeforeEach
   void startFakeTelegram() throws IOException {
     server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
@@ -41,6 +42,7 @@
           path.set(exchange.getRequestURI().getPath());
           byte[] in = exchange.getRequestBody().readAllBytes();
           raw.set(new String(in, StandardCharsets.ISO_8859_1));
+          requests.add(raw.get());
           contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
           try {
             body.set(
@@ -147,4 +149,10 @@
         HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build(),
         JsonMapper.builder().build());
   }
+
+  @Test void oversizedFirstLineProbe(){
+    channel(TOKEN,"42").sendPhoto(new byte[]{1},"x".repeat(1025));
+    assertThat(requests.getFirst()).doesNotContain("x".repeat(1025));
+  }
+
 }
--- a/backend/modules/risk/src/test/java/ai/tradepilot/risk/discipline/PreTradeGateTest.java
+++ b/backend/modules/risk/src/test/java/ai/tradepilot/risk/discipline/PreTradeGateTest.java
@@ -22,6 +22,13 @@
   @BeforeEach
   void setUp() {
     gate = new PreTradeGate(engine, ledger, watchdog, DisciplineProperties.defaults(), clock);
+  }
+
+
+  @Test void rejectFutureDecisionProbe(){assertThat(gate.check(USER,request(90,-120)).allowed()).isFalse();}
+  @Test void rejectZeroSizeProbe(){
+    var tiny=new PreTradeRequest("BTCUSD",Direction.LONG,90,NOW,new BigDecimal("0.0001"),new SetupQuality(SetupGrade.STANDARD,new BigDecimal("0.5"),"standard"));
+    assertThat(gate.check(USER,tiny).allowed() && gate.check(USER,tiny).allowedRiskPct().signum()==0).isFalse();
   }

   @Test
--- a/frontend/src/api/http.test.ts
+++ b/frontend/src/api/http.test.ts
@@ -31,6 +31,11 @@
     expect(fetchMock).toHaveBeenCalledTimes(1)
   })

+  it('rejects a response decoded after logout', async () => {
+    fetchMock.mockResolvedValue({ok:true,status:200,json:async()=>{session.clear(); return "private A"}} as unknown as Response)
+    await expect(getAuthJson('/private')).rejects.toThrow('Session changed')
+  })
+
   it('sends public requests without a token', async () => {
     fetchMock.mockResolvedValue(json(200, [1]))
     await expect(getJson('/api/v1/market/tickers')).resolves.toEqual([1])
```
