use crate::extension::html::{clean_chapter_html, select_all_json, select_first_json};
use crate::ffi::log_native_error;
use crate::model::AperireError;
use rquickjs::{Context, Ctx, Function, Object, Runtime, Value};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, OnceLock, PoisonError, mpsc};
use std::time::{Duration, Instant};

const SANDBOX_MEMORY_LIMIT_BYTES: usize = 64 * 1024 * 1024;
const SANDBOX_MAX_STACK_BYTES: usize = 2 * 1024 * 1024;
const BRIDGE_NAME: &str = "__aperireBridge";

pub trait ExtensionHostBridge: Send + Sync {
    fn fetch_json(&self, request_json: String) -> Result<String, String>;
    fn storage_get(&self, key: String) -> Option<String>;
    fn storage_set(&self, key: String, value: Option<String>);
    fn get_setting(&self, key: String) -> Option<String>;
    fn get_settings_json(&self) -> String;
    fn log(&self, level: String, message: String);
}

enum WorkerCmd {
    Dispatch {
        method: String,
        payload_json: String,
        timeout_ms: u64,
        cancel_flag: Arc<AtomicBool>,
        reply: mpsc::Sender<Result<String, AperireError>>,
    },
    Shutdown,
}

pub struct ExtensionJsEngine {
    tx: Mutex<Option<mpsc::Sender<WorkerCmd>>>,
    closed: AtomicBool,
    active_cancel: Mutex<Option<Arc<AtomicBool>>>,
}

impl ExtensionJsEngine {
    pub fn create(
        extension_id: String,
        script_source: String,
        init_timeout_ms: u64,
        host: Arc<dyn ExtensionHostBridge>,
    ) -> Result<Self, AperireError> {
        let (cmd_tx, cmd_rx) = mpsc::channel::<WorkerCmd>();
        let (init_tx, init_rx) = mpsc::channel::<Result<(), AperireError>>();

        std::thread::Builder::new()
            .name(format!("aperire-qjs-{extension_id}"))
            .stack_size(4 * 1024 * 1024)
            .spawn(move || {
                run_worker_thread(
                    extension_id,
                    script_source,
                    init_timeout_ms,
                    host,
                    init_tx,
                    cmd_rx,
                );
            })
            .map_err(|e| AperireError::Io(format!("Failed to spawn QuickJS worker: {e}")))?;

        init_rx
            .recv()
            .map_err(|_| AperireError::Io("QuickJS worker exited during init".to_owned()))??;

        Ok(Self {
            tx: Mutex::new(Some(cmd_tx)),
            closed: AtomicBool::new(false),
            active_cancel: Mutex::new(None),
        })
    }

    pub fn dispatch_raw(
        &self,
        method: String,
        payload_json: String,
        timeout_ms: u64,
    ) -> Result<String, AperireError> {
        if self.closed.load(Ordering::Acquire) {
            return Err(AperireError::Io(
                "ExtensionJsEngine is already closed".to_owned(),
            ));
        }
        let cancel_flag = Arc::new(AtomicBool::new(false));
        {
            let mut guard = self
                .active_cancel
                .lock()
                .unwrap_or_else(PoisonError::into_inner);
            *guard = Some(Arc::clone(&cancel_flag));
        }

        let (reply_tx, reply_rx) = mpsc::channel();
        let send_res = {
            let guard = self.tx.lock().unwrap_or_else(PoisonError::into_inner);
            match guard.as_ref() {
                Some(tx) => tx
                    .send(WorkerCmd::Dispatch {
                        method,
                        payload_json,
                        timeout_ms,
                        cancel_flag: Arc::clone(&cancel_flag),
                        reply: reply_tx,
                    })
                    .map_err(|_| AperireError::Io("QuickJS worker channel closed".to_owned())),
                None => Err(AperireError::Io(
                    "ExtensionJsEngine is already closed".to_owned(),
                )),
            }
        };

        let result = match send_res {
            Ok(()) => reply_rx.recv().map_err(|_| {
                AperireError::Io("QuickJS worker terminated unexpectedly".to_owned())
            })?,
            Err(e) => Err(e),
        };

        let mut guard = self
            .active_cancel
            .lock()
            .unwrap_or_else(PoisonError::into_inner);
        *guard = None;
        result
    }

    pub fn cancel_active(&self) {
        if let Ok(guard) = self.active_cancel.lock()
            && let Some(flag) = guard.as_ref()
        {
            flag.store(true, Ordering::Release);
        }
    }

    pub fn close(&self) {
        if self.closed.swap(true, Ordering::AcqRel) {
            return;
        }
        self.cancel_active();
        if let Ok(mut guard) = self.tx.lock()
            && let Some(tx) = guard.take()
        {
            let _ = tx.send(WorkerCmd::Shutdown);
        }
    }
}

impl Drop for ExtensionJsEngine {
    fn drop(&mut self) {
        self.close();
    }
}

struct FetchCompletion {
    id: u64,
    result: Result<String, String>,
}

struct InterruptState {
    deadline_ms: AtomicU64,
    cancel_flag: Mutex<Option<Arc<AtomicBool>>>,
    start_instant: Instant,
}

impl InterruptState {
    fn new() -> Self {
        Self {
            deadline_ms: AtomicU64::new(u64::MAX),
            cancel_flag: Mutex::new(None),
            start_instant: Instant::now(),
        }
    }

    fn arm(&self, timeout_ms: u64, cancel: Option<Arc<AtomicBool>>) {
        let now_ms = self.start_instant.elapsed().as_millis() as u64;
        let deadline = now_ms.saturating_add(timeout_ms.max(1));
        self.deadline_ms.store(deadline, Ordering::Release);
        if let Ok(mut guard) = self.cancel_flag.lock() {
            *guard = cancel;
        }
    }

    fn disarm(&self) {
        self.deadline_ms.store(u64::MAX, Ordering::Release);
        if let Ok(mut guard) = self.cancel_flag.lock() {
            *guard = None;
        }
    }

    fn is_cancelled(&self) -> bool {
        self.cancel_flag
            .lock()
            .ok()
            .and_then(|g| g.as_ref().map(|f| f.load(Ordering::Acquire)))
            .unwrap_or(false)
    }

    fn is_timed_out(&self) -> bool {
        let dl = self.deadline_ms.load(Ordering::Acquire);
        if dl == u64::MAX {
            return false;
        }
        (self.start_instant.elapsed().as_millis() as u64) >= dl
    }
}

struct PendingDispatchOutcome {
    done: bool,
    value: Option<Result<String, String>>,
}

fn run_worker_thread(
    extension_id: String,
    script_source: String,
    init_timeout_ms: u64,
    host: Arc<dyn ExtensionHostBridge>,
    init_tx: mpsc::Sender<Result<(), AperireError>>,
    cmd_rx: mpsc::Receiver<WorkerCmd>,
) {
    let runtime = match Runtime::new() {
        Ok(rt) => rt,
        Err(e) => {
            let _ = init_tx.send(Err(AperireError::Io(format!(
                "QuickJS Runtime::new failed: {e}"
            ))));
            return;
        }
    };
    runtime.set_memory_limit(SANDBOX_MEMORY_LIMIT_BYTES);
    runtime.set_max_stack_size(SANDBOX_MAX_STACK_BYTES);

    let interrupt_state = Arc::new(InterruptState::new());
    {
        let state = Arc::clone(&interrupt_state);
        runtime.set_interrupt_handler(Some(Box::new(move || {
            state.is_cancelled() || state.is_timed_out()
        })));
    }

    let context = match Context::full(&runtime) {
        Ok(ctx) => ctx,
        Err(e) => {
            let _ = init_tx.send(Err(AperireError::Io(format!(
                "QuickJS Context::full failed: {e}"
            ))));
            return;
        }
    };

    let (fetch_tx, fetch_rx) = mpsc::channel::<FetchCompletion>();
    let pending_fetch_ids = Arc::new(AtomicU64::new(1));
    let pending_fetch_count = Arc::new(AtomicU64::new(0));
    let dispatch_outcome = Arc::new(Mutex::new(PendingDispatchOutcome {
        done: false,
        value: None,
    }));

    // Initialize bridge & evaluate extension IIFE script.
    interrupt_state.arm(init_timeout_ms, None);
    let init_res = context.with(|ctx| -> Result<(), AperireError> {
        install_bridge(
            &ctx,
            Arc::clone(&host),
            fetch_tx.clone(),
            Arc::clone(&pending_fetch_ids),
            Arc::clone(&pending_fetch_count),
            Arc::clone(&dispatch_outcome),
        )
        .map_err(|e| AperireError::CorruptedContent(format!("Bridge install failed: {e}")))?;

        ctx.eval::<Value, _>(script_source.as_bytes())
            .map_err(|e| format_js_error(&ctx, e, &extension_id, "init"))?;
        Ok(())
    });
    if init_res.is_ok() {
        pump_jobs(&runtime);
    }
    interrupt_state.disarm();

    if let Err(err) = init_res {
        let _ = init_tx.send(Err(err));
        return;
    }
    let _ = init_tx.send(Ok(()));

    while let Ok(cmd) = cmd_rx.recv() {
        match cmd {
            WorkerCmd::Shutdown => break,
            WorkerCmd::Dispatch {
                method,
                payload_json,
                timeout_ms,
                cancel_flag,
                reply,
            } => {
                // Drain any stale fetch completions from prior cancelled calls.
                while fetch_rx.try_recv().is_ok() {}
                pending_fetch_count.store(0, Ordering::Release);
                {
                    let mut out = dispatch_outcome
                        .lock()
                        .unwrap_or_else(PoisonError::into_inner);
                    out.done = false;
                    out.value = None;
                }

                let deadline = Instant::now() + Duration::from_millis(timeout_ms.max(1));
                interrupt_state.arm(timeout_ms, Some(Arc::clone(&cancel_flag)));

                let res = execute_dispatch(
                    &runtime,
                    &context,
                    &extension_id,
                    &method,
                    &payload_json,
                    deadline,
                    &cancel_flag,
                    &fetch_rx,
                    &pending_fetch_count,
                    &dispatch_outcome,
                );

                interrupt_state.disarm();
                let _ = reply.send(res);
            }
        }
    }
}

#[allow(clippy::too_many_arguments)]
fn execute_dispatch(
    runtime: &Runtime,
    context: &Context,
    extension_id: &str,
    method: &str,
    payload_json: &str,
    deadline: Instant,
    cancel_flag: &AtomicBool,
    fetch_rx: &mpsc::Receiver<FetchCompletion>,
    pending_fetch_count: &AtomicU64,
    dispatch_outcome: &Mutex<PendingDispatchOutcome>,
) -> Result<String, AperireError> {
    let kick_res = context.with(|ctx| -> Result<(), AperireError> {
        let bridge: Object = ctx
            .globals()
            .get(BRIDGE_NAME)
            .map_err(|e| format_js_error(&ctx, e, extension_id, method))?;
        let dispatch: Function = bridge
            .get("__dispatch")
            .map_err(|e| format_js_error(&ctx, e, extension_id, method))?;
        dispatch
            .call::<_, Value>((method.to_owned(), payload_json.to_owned()))
            .map_err(|e| format_js_error(&ctx, e, extension_id, method))?;
        Ok(())
    });
    kick_res?;

    loop {
        pump_jobs(runtime);

        // Drain any fetch completions that already arrived before checking pending count.
        let mut settled_any = false;
        while let Ok(completion) = fetch_rx.try_recv() {
            pending_fetch_count.fetch_sub(1, Ordering::AcqRel);
            settle_fetch_promise(context, completion);
            settled_any = true;
        }
        if settled_any {
            pump_jobs(runtime);
        }

        if let Some(done_res) = take_dispatch_outcome(dispatch_outcome) {
            return done_res.map_err(|msg| {
                AperireError::CorruptedContent(format!("Extension '{extension_id}' failed: {msg}"))
            });
        }

        if cancel_flag.load(Ordering::Acquire) {
            return Err(AperireError::Cancelled);
        }

        let now = Instant::now();
        if now >= deadline {
            return Err(AperireError::Io(format!(
                "Extension '{extension_id}' timed out in '{method}'"
            )));
        }

        if pending_fetch_count.load(Ordering::Acquire) == 0 {
            if let Some(done_res) = take_dispatch_outcome(dispatch_outcome) {
                return done_res.map_err(|msg| {
                    AperireError::CorruptedContent(format!(
                        "Extension '{extension_id}' failed: {msg}"
                    ))
                });
            }
            return Err(AperireError::CorruptedContent(format!(
                "Extension '{extension_id}' promise remained unresolved in '{method}'"
            )));
        }

        let wait = (deadline - now).min(Duration::from_millis(50));
        match fetch_rx.recv_timeout(wait) {
            Ok(completion) => {
                pending_fetch_count.fetch_sub(1, Ordering::AcqRel);
                settle_fetch_promise(context, completion);
                while let Ok(more) = fetch_rx.try_recv() {
                    pending_fetch_count.fetch_sub(1, Ordering::AcqRel);
                    settle_fetch_promise(context, more);
                }
            }
            Err(mpsc::RecvTimeoutError::Timeout) => {}
            Err(mpsc::RecvTimeoutError::Disconnected) => {
                return Err(AperireError::Io(
                    "Host fetch channel disconnected".to_owned(),
                ));
            }
        }
    }
}

fn take_dispatch_outcome(
    dispatch_outcome: &Mutex<PendingDispatchOutcome>,
) -> Option<Result<String, String>> {
    let mut guard = dispatch_outcome
        .lock()
        .unwrap_or_else(PoisonError::into_inner);
    if guard.done { guard.value.take() } else { None }
}

fn pump_jobs(runtime: &Runtime) {
    while runtime.is_job_pending() {
        match runtime.execute_pending_job() {
            Ok(true) => {}
            Ok(false) => break,
            Err(_) => break,
        }
    }
}

fn settle_fetch_promise(context: &Context, completion: FetchCompletion) {
    let _ = context.with(|ctx| -> rquickjs::Result<()> {
        let globals = ctx.globals();
        let bridge: Object = globals.get(BRIDGE_NAME)?;
        match completion.result {
            Ok(json_body) => {
                let f: Function = bridge.get("__resolveFetch")?;
                f.call::<_, ()>((completion.id as f64, json_body))?;
            }
            Err(err_msg) => {
                let f: Function = bridge.get("__rejectFetch")?;
                f.call::<_, ()>((completion.id as f64, err_msg))?;
            }
        }
        Ok(())
    });
}

fn install_bridge<'js>(
    ctx: &Ctx<'js>,
    host: Arc<dyn ExtensionHostBridge>,
    fetch_tx: mpsc::Sender<FetchCompletion>,
    pending_fetch_ids: Arc<AtomicU64>,
    pending_fetch_count: Arc<AtomicU64>,
    dispatch_outcome: Arc<Mutex<PendingDispatchOutcome>>,
) -> rquickjs::Result<()> {
    let bridge = Object::new(ctx.clone())?;

    // Pure-Rust in-process HTML/CSS selector & cleaner bridge (zero JNI overhead).
    bridge.set(
        "htmlSelectAll",
        Function::new(ctx.clone(), |html: String, selector: String| -> String {
            select_all_json(&html, &selector).unwrap_or_else(|_| "[]".to_owned())
        })?,
    )?;
    bridge.set(
        "htmlSelectFirst",
        Function::new(ctx.clone(), |html: String, selector: String| -> String {
            select_first_json(&html, &selector).unwrap_or_else(|_| "null".to_owned())
        })?,
    )?;
    bridge.set(
        "htmlCleanChapter",
        Function::new(ctx.clone(), |html: String| -> String {
            clean_chapter_html(&html)
        })?,
    )?;

    // Sync host KV/settings/logging callbacks.
    {
        let h = Arc::clone(&host);
        bridge.set(
            "storageGet",
            Function::new(ctx.clone(), move |key: String| -> Option<String> {
                h.storage_get(key)
            })?,
        )?;
    }
    {
        let h = Arc::clone(&host);
        bridge.set(
            "storageSet",
            Function::new(ctx.clone(), move |key: String, value: Option<String>| {
                h.storage_set(key, value);
            })?,
        )?;
    }
    {
        let h = Arc::clone(&host);
        bridge.set(
            "getSetting",
            Function::new(ctx.clone(), move |key: String| -> Option<String> {
                h.get_setting(key)
            })?,
        )?;
    }
    {
        let h = Arc::clone(&host);
        bridge.set(
            "getSettings",
            Function::new(ctx.clone(), move || -> String { h.get_settings_json() })?,
        )?;
    }
    {
        let h = Arc::clone(&host);
        bridge.set(
            "log",
            Function::new(ctx.clone(), move |level: String, message: String| {
                h.log(level, message);
            })?,
        )?;
    }

    // Dispatch resolution callbacks.
    {
        let out = Arc::clone(&dispatch_outcome);
        bridge.set(
            "__onResult",
            Function::new(ctx.clone(), move |payload: String| {
                let mut guard = out.lock().unwrap_or_else(PoisonError::into_inner);
                guard.done = true;
                guard.value = Some(Ok(payload));
            })?,
        )?;
    }
    {
        let out = Arc::clone(&dispatch_outcome);
        bridge.set(
            "__onError",
            Function::new(ctx.clone(), move |message: String| {
                let mut guard = out.lock().unwrap_or_else(PoisonError::into_inner);
                guard.done = true;
                guard.value = Some(Err(if message.trim().is_empty() {
                    "Unknown JS error".to_owned()
                } else {
                    message
                }));
            })?,
        )?;
    }

    // Async fetch starter returning a numeric request ID; JS wrapper creates & tracks the Promise.
    {
        let h = Arc::clone(&host);
        let tx = fetch_tx;
        let ids = pending_fetch_ids;
        let count = pending_fetch_count;
        bridge.set(
            "__startFetch",
            Function::new(ctx.clone(), move |request_json: String| -> f64 {
                let id = ids.fetch_add(1, Ordering::AcqRel);
                count.fetch_add(1, Ordering::AcqRel);
                let sender = shared_fetch_pool();
                if sender
                    .send(SharedFetchTask {
                        id,
                        request_json,
                        host: Arc::clone(&h),
                        done_tx: tx.clone(),
                    })
                    .is_err()
                {
                    let _ = tx.send(FetchCompletion {
                        id,
                        result: Err("Fetch worker pool unavailable".to_owned()),
                    });
                }
                id as f64
            })?,
        )?;
    }

    ctx.globals().set(BRIDGE_NAME, bridge)?;

    // Install JS-side Promise registry for concurrent `fetch()` calls.
    let bootstrap = format!(
        r#"(function() {{
  const b = globalThis.{BRIDGE_NAME};
  const pending = new Map();
  b.fetch = function(requestJson) {{
    return new Promise(function(resolve, reject) {{
      const id = b.__startFetch(String(requestJson));
      pending.set(id, {{ resolve: resolve, reject: reject }});
    }});
  }};
  b.__resolveFetch = function(id, payload) {{
    const entry = pending.get(id);
    if (entry) {{
      pending.delete(id);
      entry.resolve(payload);
    }}
  }};
  b.__rejectFetch = function(id, msg) {{
    const entry = pending.get(id);
    if (entry) {{
      pending.delete(id);
      entry.reject(new Error(msg));
    }}
  }};
  b.__dispatch = function(method, payloadJson) {{
    try {{
      Promise.resolve(globalThis.__aperireDispatch(method, payloadJson)).then(
        function(res) {{ b.__onResult(res == null ? "null" : String(res)); }},
        function(err) {{ b.__onError(err && err.message ? String(err.message) : String(err)); }}
      );
    }} catch (err) {{
      b.__onError(err && err.message ? String(err.message) : String(err));
    }}
  }};
}})();"#
    );
    ctx.eval::<Value, _>(bootstrap.as_bytes())?;
    Ok(())
}

struct SharedFetchTask {
    id: u64,
    request_json: String,
    host: Arc<dyn ExtensionHostBridge>,
    done_tx: mpsc::Sender<FetchCompletion>,
}

const FETCH_POOL_WORKERS: usize = 4;
static SHARED_FETCH_POOL: OnceLock<mpsc::Sender<SharedFetchTask>> = OnceLock::new();

fn shared_fetch_pool() -> &'static mpsc::Sender<SharedFetchTask> {
    SHARED_FETCH_POOL.get_or_init(|| {
        let (job_tx, job_rx) = mpsc::channel::<SharedFetchTask>();
        let shared_rx = Arc::new(Mutex::new(job_rx));
        for i in 0..FETCH_POOL_WORKERS {
            let rx = Arc::clone(&shared_rx);
            if let Err(e) = std::thread::Builder::new()
                .name(format!("aperire-ext-fetch-{i}"))
                .stack_size(512 * 1024)
                .spawn(move || {
                    loop {
                        let job = {
                            let guard = match rx.lock() {
                                Ok(g) => g,
                                Err(_) => break,
                            };
                            guard.recv()
                        };
                        match job {
                            Ok(task) => {
                                let result = task.host.fetch_json(task.request_json);
                                let _ = task.done_tx.send(FetchCompletion {
                                    id: task.id,
                                    result,
                                });
                            }
                            Err(_) => break,
                        }
                    }
                })
            {
                log_native_error(&format!("Failed to spawn fetch worker {i}: {e}"));
            }
        }
        job_tx
    })
}

fn format_js_error(
    ctx: &Ctx<'_>,
    err: rquickjs::Error,
    extension_id: &str,
    stage: &str,
) -> AperireError {
    if matches!(err, rquickjs::Error::Exception) {
        let caught = ctx.catch();
        if let Some(obj) = caught.as_object() {
            let msg = obj
                .get::<_, String>("message")
                .ok()
                .filter(|s| !s.is_empty());
            let stack = obj.get::<_, String>("stack").ok().filter(|s| !s.is_empty());
            let detail = match (msg, stack) {
                (Some(m), Some(s)) => format!("{m} ({s})"),
                (Some(m), None) => m,
                (None, Some(s)) => s,
                (None, None) => format!("{caught:?}"),
            };
            return AperireError::CorruptedContent(format!(
                "Extension '{extension_id}' failed in '{stage}': {detail}"
            ));
        }
    }
    AperireError::CorruptedContent(format!(
        "Extension '{extension_id}' failed in '{stage}': {err}"
    ))
}

#[cfg(test)]
mod tests {
    use super::*;

    struct MockHost;
    impl ExtensionHostBridge for MockHost {
        fn fetch_json(&self, request_json: String) -> Result<String, String> {
            Ok(format!(
                r#"{{"status":200,"finalUrl":"https://example.com","body":"<div class=\"item\">hello {}</div>","headers":{{}}}}"#,
                request_json.len()
            ))
        }
        fn storage_get(&self, _key: String) -> Option<String> {
            Some("stored".to_owned())
        }
        fn storage_set(&self, _key: String, _value: Option<String>) {}
        fn get_setting(&self, _key: String) -> Option<String> {
            None
        }
        fn get_settings_json(&self) -> String {
            "{}".to_owned()
        }
        fn log(&self, _level: String, _message: String) {}
    }

    #[test]
    fn quickjs_runs_async_fetch_and_in_process_rust_html_selector() {
        let script = r#"
            globalThis.__aperireDispatch = async function(method, payloadJson) {
                const resp = JSON.parse(await globalThis.__aperireBridge.fetch('{"url":"https://example.com"}'));
                const el = JSON.parse(globalThis.__aperireBridge.htmlSelectFirst(resp.body, '.item'));
                const kv = globalThis.__aperireBridge.storageGet('k');
                return JSON.stringify({ method: method, text: el.text, kv: kv });
            };
        "#;
        let engine = ExtensionJsEngine::create(
            "test.ext".to_owned(),
            script.to_owned(),
            5000,
            Arc::new(MockHost),
        )
        .unwrap();
        let res = engine
            .dispatch_raw("search".to_owned(), "{}".to_owned(), 5000)
            .unwrap();
        assert!(res.contains(r#""method":"search""#));
        assert!(res.contains(r#""kv":"stored""#));
        assert!(res.contains("hello"));
    }

    #[test]
    fn quickjs_interrupts_infinite_loop_on_timeout() {
        let script = r#"
            globalThis.__aperireDispatch = function() {
                while (true) {}
            };
        "#;
        let engine = ExtensionJsEngine::create(
            "test.loop".to_owned(),
            script.to_owned(),
            5000,
            Arc::new(MockHost),
        )
        .unwrap();
        let err = engine.dispatch_raw("hang".to_owned(), "{}".to_owned(), 150);
        assert!(err.is_err());
    }
}
