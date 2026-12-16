// The landing page: Swedish alt texts, the MCP line, copy buttons and the interactive set logger.
(function () {
  var swedish = window.tungLang === "sv";
  if (swedish) {
    document.querySelectorAll("[data-sv-alt]").forEach(function (el) { el.alt = el.getAttribute("data-sv-alt"); });
  }

  // A server of one's own shows its own address in the MCP line.
  var mcpLine = document.getElementById("mcp-line");
  if (mcpLine && location.protocol === "https:" && location.host !== "tung.xuper.fun") {
    mcpLine.textContent = "claude mcp add --transport http tung " + location.origin + "/mcp";
  }

  // Copy buttons: the text of the code block they name.
  document.querySelectorAll("button.copy").forEach(function (copy) {
    var label = copy.textContent;
    var timer = 0;
    copy.addEventListener("click", function () {
      var target = document.getElementById(copy.getAttribute("data-copy"));
      if (!target || !navigator.clipboard) return;
      navigator.clipboard.writeText(target.textContent).then(function () {
        copy.textContent = swedish ? "Kopierad" : "Copied";
        clearTimeout(timer);
        timer = setTimeout(function () { copy.textContent = label; }, 2000);
      });
    });
  });

  // --- Interactive set logger (barbell plate weight scale + core tap-jump, reps, records and rest timer; verified by SiteTest) ---
  var area = document.getElementById("ruler-area");
  var strip = document.getElementById("strip");
  var input = document.getElementById("ruler");
  var weightEl = document.getElementById("weight");
  var repsEl = document.getElementById("reps");
  var fieldWeight = document.getElementById("field-weight");
  var fieldReps = document.getElementById("field-reps");
  var stepDownBtn = document.getElementById("step-down");
  var stepUpBtn = document.getElementById("step-up");
  var stepDownLabel = document.getElementById("step-down-label");
  var stepUpLabel = document.getElementById("step-up-label");
  var deltaEl = document.getElementById("delta");
  var statusEl = document.getElementById("inst-status");
  var logBtn = document.getElementById("log-set");
  var logLabel = document.getElementById("log-label");
  var logCheck = logBtn && logBtn.querySelector(".log-check");
  var resetBtn = document.getElementById("reset-set");
  if (!area || !strip || !input || !weightEl || !repsEl ||
      !fieldWeight || !fieldReps || !stepDownBtn || !stepUpBtn ||
      !stepDownLabel || !stepUpLabel || !deltaEl || !statusEl ||
      !logBtn || !logLabel || !logCheck || !resetBtn) return;

  var WEIGHT_MIN = 20;
  var WEIGHT_SPLIT = 100;
  var WEIGHT_MAX = 300;
  var WEIGHT_STEP_LOW = 2.5;
  var WEIGHT_STEP_HIGH = 5;
  var WEIGHT_LABEL = 10;
  var WEIGHT_JUMP_EVERY = 10;
  var REPS_MIN = 0;
  var REPS_MAX = 100;
  var REPS_STEP = 1;
  var REPS_LABEL = 5;
  var REPS_JUMP_EVERY = 5;
  var E1RM_MAX_REPS = 12;
  var DEFAULT_REST_SECONDS = 90;

  var LAST_WEIGHT = 77.5;
  var LAST_REPS = 8;
  var LAST_E1RM = LAST_WEIGHT * (1 + LAST_REPS / 30);

  var weightValues = [];
  for (var kg = WEIGHT_MIN; kg <= WEIGHT_SPLIT; kg += WEIGHT_STEP_LOW) weightValues.push(kg);
  for (var w = WEIGHT_SPLIT + WEIGHT_STEP_HIGH; w <= WEIGHT_MAX; w += WEIGHT_STEP_HIGH) weightValues.push(w);

  var repsValues = [];
  for (var r = REPS_MIN; r <= REPS_MAX; r += REPS_STEP) repsValues.push(r);

  var still = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var mode = "weight";
  var weightIndex = weightValues.indexOf(80);
  var repsIndex = repsValues.indexOf(8);
  var pendingIndex = weightIndex;
  function tickPx() { return mode === "weight" ? 18 : 14; }
  var pos = weightIndex * tickPx();
  var shown = -1;
  var logged = false;
  var restLeft = DEFAULT_REST_SECONDS;
  var restTimer = 0;

  function activeValues() { return mode === "weight" ? weightValues : repsValues; }
  function currentIndex() { return mode === "weight" ? weightIndex : repsIndex; }
  function setCurrentIndex(i) {
    if (mode === "weight") weightIndex = i;
    else repsIndex = i;
  }
  function maxPos() { return (activeValues().length - 1) * tickPx(); }
  function clampPos(x) { return Math.max(0, Math.min(maxPos(), x)); }
  function clampIndex(i) { return Math.max(0, Math.min(activeValues().length - 1, i)); }

  function valueAtPos(px) {
    var values = activeValues();
    var f = clampPos(px) / tickPx();
    var lo = Math.floor(f);
    var hi = Math.min(values.length - 1, Math.ceil(f));
    return values[lo] + (values[hi] - values[lo]) * (f - lo);
  }

  // Same snap-to-round-number jump as core/Ruler.kt (jumpTarget): nearest 10 kg or 5 reps.
  function jumpTarget(value, toward) {
    var values = activeValues();
    var minVal = values[0];
    var maxVal = values[values.length - 1];
    var jumpEvery = mode === "weight" ? WEIGHT_JUMP_EVERY : REPS_JUMP_EVERY;
    var eps = 1e-6;
    var tapped = Math.max(minVal, Math.min(maxVal, value));
    var lower = Math.floor(tapped / jumpEvery + eps) * jumpEvery;
    var upper = lower + jumpEvery;
    var below = tapped - lower;
    var above = upper - tapped;
    var target;
    if (Math.abs(below - above) > eps) {
      target = below < above ? lower : upper;
    } else if (Math.abs(toward - lower) < Math.abs(toward - upper) - eps) {
      target = lower;
    } else {
      target = upper;
    }
    var minSnap = Math.ceil(minVal / jumpEvery - eps) * jumpEvery;
    var maxSnap = Math.floor(maxVal / jumpEvery + eps) * jumpEvery;
    return Math.max(minSnap, Math.min(maxSnap, target));
  }

  function formatNum(v) {
    var s = Number.isInteger(v) ? String(v) : v.toFixed(1);
    return swedish ? s.replace(".", ",") : s;
  }

  function formatInt(n) {
    var s = String(Math.round(n));
    if (s.length <= 3) return s;
    var sep = swedish ? " " : ",";
    return s.replace(/\B(?=(\d{3})+(?!\d))/g, sep);
  }

  function estimated1Rm(weight, reps) {
    if (reps < 1 || reps > E1RM_MAX_REPS) return null;
    return reps === 1 ? weight : weight * (1 + reps / 30);
  }

  // Same priority as core/progress/Records.kt (beatsRecord): heaviest -> estimated 1RM -> most reps.
  function beatsRecord(weight, reps) {
    if (reps < 1) return null;
    if (weight > LAST_WEIGHT) return "HEAVIEST_WEIGHT";
    var e1rm = estimated1Rm(weight, reps);
    if (e1rm !== null && e1rm > LAST_E1RM) return "BEST_E1RM";
    if (weight <= LAST_WEIGHT && reps > LAST_REPS) return "MOST_REPS";
    return null;
  }

  function formatRest(sec) {
    var m = Math.floor(sec / 60);
    var s = sec % 60;
    var clock = m + ":" + (s < 10 ? "0" : "") + s;
    return (swedish ? "Vila · " : "Rest · ") + clock;
  }

  function clearLogged() {
    if (!logged) return;
    logged = false;
    if (restTimer) {
      clearInterval(restTimer);
      restTimer = 0;
    }
    logBtn.classList.remove("is-logged");
    logCheck.hidden = true;
    resetBtn.hidden = true;
    updateReadouts();
  }

  function buildStrip() {
    var values = activeValues();
    var tp = tickPx();
    input.max = String(values.length - 1);
    input.setAttribute("aria-label", mode === "weight" ? (swedish ? "Vikt" : "Weight") : "Reps");
    var html = "";
    values.forEach(function (v, i) {
      var major = mode === "weight" ? (v % WEIGHT_LABEL === 0) : (v % REPS_LABEL === 0);
      html += '<div class="tick' + (major ? " major" : "") + '" style="left:' + (i * tp) + 'px"></div>';
      if (major) html += '<div class="label" style="left:' + (i * tp) + 'px">' + formatNum(v) + "</div>";
    });
    strip.innerHTML = html;
    strip.style.width = (values.length * tp) + "px";
  }

  function updateReadouts() {
    var weight = weightValues[weightIndex];
    var reps = repsValues[repsIndex];
    weightEl.textContent = formatNum(weight);
    repsEl.textContent = String(reps);

    var values = activeValues();
    var idx = currentIndex();
    stepDownBtn.disabled = idx === 0;
    stepUpBtn.disabled = idx === values.length - 1;

    if (mode === "weight") {
      var downStep = idx > 0 ? weight - weightValues[idx - 1] : WEIGHT_STEP_LOW;
      var upStep = idx < values.length - 1 ? weightValues[idx + 1] - weight : WEIGHT_STEP_HIGH;
      stepDownLabel.textContent = formatNum(downStep) + " kg";
      stepUpLabel.textContent = formatNum(upStep) + " kg";
    } else {
      stepDownLabel.textContent = "1 rep";
      stepUpLabel.textContent = "1 rep";
    }

    var dw = weight - LAST_WEIGHT;
    var dr = reps - LAST_REPS;
    if (dw !== 0) {
      deltaEl.hidden = false;
      deltaEl.classList.toggle("is-neg", dw < 0);
      deltaEl.textContent = (dw > 0 ? "+" : "−") + formatNum(Math.abs(dw)) + " kg";
    } else if (dr !== 0) {
      deltaEl.hidden = false;
      deltaEl.classList.toggle("is-neg", dr < 0);
      deltaEl.textContent = (dr > 0 ? "+" : "−") + Math.abs(dr) + (Math.abs(dr) === 1 ? " rep" : " reps");
    } else {
      deltaEl.hidden = true;
    }

    var e1rm = estimated1Rm(weight, reps);
    var record = beatsRecord(weight, reps);
    statusEl.classList.toggle("is-record", record !== null);
    if (record !== null) {
      if (e1rm !== null) {
        statusEl.textContent = (swedish ? "Nytt rekord · 1RM " : "New record · 1RM ") + formatInt(e1rm) + " kg";
      } else if (record === "HEAVIEST_WEIGHT") {
        statusEl.textContent = (swedish ? "Nytt rekord · " : "New record · ") + formatNum(weight) + " kg";
      } else {
        statusEl.textContent = (swedish ? "Nytt rekord · " : "New record · ") + reps + " reps";
      }
    } else if (e1rm !== null) {
      statusEl.textContent = (swedish ? "Uppsk. 1RM " : "Est. 1RM ") + formatInt(e1rm) + " kg";
    } else {
      statusEl.textContent = (swedish ? "Volym " : "Volume ") + formatInt(weight * reps) + " kg";
    }

    if (!logged) {
      logLabel.textContent = (swedish ? "Logga set · " : "Log set · ") + formatNum(weight) + " × " + reps;
    }
  }

  function render() {
    var tp = tickPx();
    strip.style.transform = "translateX(" + (area.clientWidth / 2 - pos) + "px)";
    var index = clampIndex(Math.round(pos / tp));
    if (index !== shown) {
      shown = index;
      setCurrentIndex(index);
      var val = activeValues()[index];
      input.value = String(index);
      input.setAttribute("aria-valuetext", formatNum(val) + (mode === "weight" ? " kg" : " reps"));
      updateReadouts();
    }
  }

  var frame = 0;
  var settling = false;
  function stop() {
    if (frame) cancelAnimationFrame(frame);
    frame = 0;
    settling = false;
  }

  // Eases to a tick: what a release, a key, a step button or a tap ends with.
  function settle(target) {
    stop();
    var tp = tickPx();
    var targetIdx = clampIndex(Math.round(target / tp));
    pendingIndex = targetIdx;
    target = targetIdx * tp;
    if (still) { pos = target; render(); return; }
    settling = true;
    var from = pos, start = performance.now(), duration = 220;
    (function step(now) {
      var t = Math.min(1, (now - start) / duration);
      pos = from + (target - from) * (1 - Math.pow(1 - t, 3));
      render();
      if (t < 1) {
        frame = requestAnimationFrame(step);
      } else {
        frame = 0;
        settling = false;
      }
    })(start);
  }

  // A flick carries on and slows down, then settles where it would stop.
  function glide(velocity) {
    stop();
    if (still || Math.abs(velocity) < 0.05) { settle(pos); return; }
    var last = performance.now();
    (function step(now) {
      var dt = Math.min(32, now - last); last = now;
      pos = clampPos(pos - velocity * dt);
      velocity *= Math.pow(0.995, dt);
      render();
      if (Math.abs(velocity) < 0.05 || pos === 0 || pos === maxPos()) { frame = 0; settle(pos); return; }
      frame = requestAnimationFrame(step);
    })(last);
  }

  function setMode(nextMode) {
    if (mode === nextMode) return;
    clearLogged();
    stop();
    mode = nextMode;
    pendingIndex = currentIndex();
    fieldWeight.classList.toggle("active", mode === "weight");
    fieldWeight.setAttribute("aria-pressed", String(mode === "weight"));
    fieldReps.classList.toggle("active", mode === "reps");
    fieldReps.setAttribute("aria-pressed", String(mode === "reps"));
    buildStrip();
    shown = -1;
    pos = currentIndex() * tickPx();
    render();
  }

  fieldWeight.addEventListener("click", function () { setMode("weight"); });
  fieldReps.addEventListener("click", function () { setMode("reps"); });

  function stepBy(delta) {
    clearLogged();
    var base = settling ? pendingIndex : currentIndex();
    var targetIndex = clampIndex(base + delta);
    settle(targetIndex * tickPx());
  }

  stepDownBtn.addEventListener("click", function () { stepBy(-1); });
  stepUpBtn.addEventListener("click", function () { stepBy(1); });

  logBtn.addEventListener("click", function () {
    if (logged) return;
    logged = true;
    restLeft = DEFAULT_REST_SECONDS;
    logBtn.classList.add("is-logged");
    logCheck.hidden = false;
    resetBtn.hidden = false;
    logLabel.textContent = formatRest(restLeft);
    restTimer = setInterval(function () {
      restLeft -= 1;
      if (restLeft <= 0) {
        clearInterval(restTimer);
        restTimer = 0;
        logLabel.textContent = swedish ? "Vila klar" : "Rest done";
      } else {
        logLabel.textContent = formatRest(restLeft);
      }
    }, 1000);
  });

  resetBtn.addEventListener("click", clearLogged);

  var dragging = false, startX = 0, startPos = 0, moved = 0, samples = [];
  area.addEventListener("pointerdown", function (e) {
    clearLogged();
    stop();
    dragging = true; moved = 0;
    startX = e.clientX; startPos = pos;
    samples = [{ x: e.clientX, t: e.timeStamp }];
    area.setPointerCapture(e.pointerId);
    area.classList.add("dragging");
  });
  area.addEventListener("pointermove", function (e) {
    if (!dragging) return;
    moved = Math.max(moved, Math.abs(e.clientX - startX));
    pos = clampPos(startPos - (e.clientX - startX));
    samples.push({ x: e.clientX, t: e.timeStamp });
    if (samples.length > 6) samples.shift();
    render();
  });
  function release(e) {
    if (!dragging) return;
    dragging = false;
    area.classList.remove("dragging");
    if (moved < 6) {
      // A tap: to the nearest round ten (or five reps) under the finger, as in the app.
      var rect = area.getBoundingClientRect();
      var underPos = clampPos(pos + (e.clientX - rect.left - rect.width / 2));
      var targetVal = jumpTarget(valueAtPos(underPos), valueAtPos(pos));
      var targetIdx = activeValues().indexOf(targetVal);
      if (targetIdx >= 0) settle(targetIdx * tickPx());
      return;
    }
    var first = samples[0], lastSample = samples[samples.length - 1];
    var dt = lastSample.t - first.t;
    glide(dt > 0 && e.timeStamp - lastSample.t < 80 ? (lastSample.x - first.x) / dt : 0);
  }
  area.addEventListener("pointerup", release);
  area.addEventListener("pointercancel", release);

  // Keys and screen readers move the hidden range input; the strip follows.
  input.addEventListener("input", function () {
    clearLogged();
    settle(Number(input.value) * tickPx());
  });
  window.addEventListener("resize", render);

  buildStrip();
  render();
})();
