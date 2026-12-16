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

  // --- Interactive set logger (matches core/Ruler.kt and core/progress/Sessions.kt) ---
  var area = document.getElementById("ruler-area");
  var strip = document.getElementById("strip");
  var input = document.getElementById("ruler");
  var weightEl = document.getElementById("weight");
  var repsEl = document.getElementById("reps");
  if (!area || !strip || !input || !weightEl || !repsEl) return;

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
  var logCheck = logBtn ? logBtn.querySelector(".log-check") : null;
  var resetBtn = document.getElementById("reset-set");

  var TICK = 12; // px between ticks, identical in weight and reps mode
  var LAST_WEIGHT = 77.5;
  var LAST_REPS = 8;
  var LAST_E1RM = LAST_WEIGHT * (1 + LAST_REPS / 30);
  var E1RM_MAX_REPS = 12;

  var weightValues = [];
  for (var kg = 0; kg <= 30; kg++) weightValues.push(kg);
  for (var w = 32.5; w <= 300; w += 2.5) weightValues.push(w);

  var repsValues = [];
  for (var r = 1; r <= 50; r++) repsValues.push(r);

  var still = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var mode = "weight";
  var weightIndex = weightValues.indexOf(80);
  var repsIndex = repsValues.indexOf(8);
  var pos = weightIndex * TICK;
  var shown = -1;
  var logged = false;
  var restLeft = 90;
  var restTimer = 0;

  function activeValues() { return mode === "weight" ? weightValues : repsValues; }
  function currentIndex() { return mode === "weight" ? weightIndex : repsIndex; }
  function setCurrentIndex(i) {
    if (mode === "weight") weightIndex = i;
    else repsIndex = i;
  }
  function maxPos() { return (activeValues().length - 1) * TICK; }
  function clampPos(x) { return Math.max(0, Math.min(maxPos(), x)); }
  function clampIndex(i) { return Math.max(0, Math.min(activeValues().length - 1, i)); }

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
    if (logBtn) logBtn.classList.remove("is-logged");
    if (logCheck) logCheck.hidden = true;
    if (resetBtn) resetBtn.hidden = true;
    updateReadouts();
  }

  function buildStrip() {
    var values = activeValues();
    input.max = String(values.length - 1);
    input.setAttribute("aria-label", mode === "weight" ? (swedish ? "Vikt" : "Weight") : "Reps");
    var html = "";
    values.forEach(function (v, i) {
      var major = mode === "weight"
        ? (v < 30 ? v % 5 === 0 : v % 10 === 0)
        : (v === 1 || v % 5 === 0);
      html += '<div class="tick' + (major ? " major" : "") + '" style="left:' + (i * TICK) + 'px"></div>';
      if (major) html += '<div class="label" style="left:' + (i * TICK) + 'px">' + formatNum(v) + "</div>";
    });
    strip.innerHTML = html;
    strip.style.width = (values.length * TICK) + "px";
  }

  function updateReadouts() {
    var weight = weightValues[weightIndex];
    var reps = repsValues[repsIndex];
    weightEl.textContent = formatNum(weight);
    repsEl.textContent = String(reps);

    var values = activeValues();
    var idx = currentIndex();
    if (stepDownBtn) stepDownBtn.disabled = idx === 0;
    if (stepUpBtn) stepUpBtn.disabled = idx === values.length - 1;

    if (stepDownLabel && stepUpLabel) {
      if (mode === "weight") {
        var downStep = idx > 0 ? weight - weightValues[idx - 1] : 1;
        var upStep = idx < values.length - 1 ? weightValues[idx + 1] - weight : 2.5;
        stepDownLabel.textContent = formatNum(downStep) + " kg";
        stepUpLabel.textContent = formatNum(upStep) + " kg";
      } else {
        stepDownLabel.textContent = "1 rep";
        stepUpLabel.textContent = "1 rep";
      }
    }

    if (deltaEl) {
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
    }

    if (statusEl) {
      var e1rm = estimated1Rm(weight, reps);
      var beats = weight > LAST_WEIGHT || (e1rm !== null && e1rm > LAST_E1RM);
      statusEl.classList.toggle("is-record", beats);
      if (e1rm !== null) {
        var rounded = formatInt(e1rm);
        if (beats) {
          statusEl.textContent = (swedish ? "Nytt rekord · 1RM " : "New record · 1RM ") + rounded + " kg";
        } else {
          statusEl.textContent = (swedish ? "Uppsk. 1RM " : "Est. 1RM ") + rounded + " kg";
        }
      } else {
        var vol = formatInt(weight * reps);
        statusEl.textContent = (swedish ? "Volym " : "Volume ") + vol + " kg";
      }
    }

    if (logLabel && !logged) {
      logLabel.textContent = (swedish ? "Logga set · " : "Log set · ") + formatNum(weight) + " × " + reps;
    }
  }

  function render() {
    strip.style.transform = "translateX(" + (area.clientWidth / 2 - pos) + "px)";
    var index = clampIndex(Math.round(pos / TICK));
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
  function stop() { if (frame) cancelAnimationFrame(frame); frame = 0; }

  // Eases to a tick: what a release, a key, a step button or a tap ends with.
  function settle(target) {
    stop();
    target = clampPos(Math.round(target / TICK) * TICK);
    if (still) { pos = target; render(); return; }
    var from = pos, start = performance.now(), duration = 220;
    (function step(now) {
      var t = Math.min(1, (now - start) / duration);
      pos = from + (target - from) * (1 - Math.pow(1 - t, 3));
      render();
      frame = t < 1 ? requestAnimationFrame(step) : 0;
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
    if (fieldWeight) {
      fieldWeight.classList.toggle("active", mode === "weight");
      fieldWeight.setAttribute("aria-pressed", String(mode === "weight"));
    }
    if (fieldReps) {
      fieldReps.classList.toggle("active", mode === "reps");
      fieldReps.setAttribute("aria-pressed", String(mode === "reps"));
    }
    buildStrip();
    shown = -1;
    pos = currentIndex() * TICK;
    render();
  }

  if (fieldWeight) fieldWeight.addEventListener("click", function () { setMode("weight"); });
  if (fieldReps) fieldReps.addEventListener("click", function () { setMode("reps"); });

  function stepBy(delta) {
    clearLogged();
    var targetIndex = clampIndex(currentIndex() + delta);
    settle(targetIndex * TICK);
  }

  if (stepDownBtn) stepDownBtn.addEventListener("click", function () { stepBy(-1); });
  if (stepUpBtn) stepUpBtn.addEventListener("click", function () { stepBy(1); });

  if (logBtn) {
    logBtn.addEventListener("click", function () {
      if (logged) return;
      logged = true;
      restLeft = 90;
      logBtn.classList.add("is-logged");
      if (logCheck) logCheck.hidden = false;
      if (resetBtn) resetBtn.hidden = false;
      if (logLabel) logLabel.textContent = formatRest(restLeft);
      restTimer = setInterval(function () {
        restLeft -= 1;
        if (restLeft <= 0) {
          clearInterval(restTimer);
          restTimer = 0;
          if (logLabel) logLabel.textContent = swedish ? "Vila klar" : "Rest done";
        } else if (logLabel) {
          logLabel.textContent = formatRest(restLeft);
        }
      }, 1000);
    });
  }

  if (resetBtn) {
    resetBtn.addEventListener("click", clearLogged);
  }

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
    if (moved < 4) {
      // A tap: to the tick under the finger, as the app's tap does.
      var rect = area.getBoundingClientRect();
      settle(pos + (e.clientX - rect.left - rect.width / 2));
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
    settle(Number(input.value) * TICK);
  });
  area.addEventListener("click", function () { input.focus({ preventScroll: true }); });
  window.addEventListener("resize", render);

  buildStrip();
  render();
})();
