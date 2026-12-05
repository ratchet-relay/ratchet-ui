// Placeholder page until the look and feel is chosen: shows the setup state from the backend.

interface SetupStepView {
  step: string;
  state: "todo" | "done" | "preset";
}

interface SetupView {
  mode: "setup" | "done";
  steps: SetupStepView[];
  next: string | null;
}

async function show(): Promise<void> {
  const status = document.getElementById("status");
  const steps = document.getElementById("steps");
  if (status === null || steps === null) {
    return;
  }
  try {
    const response = await fetch("/api/setup", { headers: { Accept: "application/json" } });
    if (!response.ok) {
      status.textContent = `The server answered ${response.status}.`;
      return;
    }
    const setup = (await response.json()) as SetupView;
    status.textContent =
      setup.mode === "done"
        ? "Setup is finished."
        : "Setup is not finished. The setup token is in the server log.";
    for (const s of setup.steps) {
      const item = document.createElement("li");
      item.textContent = `${s.step}: ${s.state}`;
      steps.appendChild(item);
    }
  } catch {
    status.textContent = "The server cannot be reached.";
  }
}

void show();
