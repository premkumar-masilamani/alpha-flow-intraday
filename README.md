# alpha-flow-intraday
Real-time intraday trading engine and automated options selector for Angel One SmartAPI and NSE derivatives.

## Running Locally

### Option A: All-in-One with `mprocs` (Optional, Recommended for Productivity)
For a single-command workflow with separate scrollable log panes for the backend, frontend, and an interactive `psql` terminal, install [`mprocs`](https://github.com/pvolok/mprocs):

```bash
brew install mprocs
```

Then start the backend, frontend, and `psql` panes with:

```bash
make        # or: make run
```

*(Ensure PostgreSQL is running first via `make run_database` if not already started.)*

On macOS, `make` / `make run` automatically wraps `mprocs` with `caffeinate -is` so the system stays awake while `mprocs` is running (the display may still dim or sleep). When `mprocs` exits, the sleep lock is released. On non-macOS systems, `mprocs` runs directly.

* Use `↑` / `↓` (or `j` / `k`) to switch between **backend**, **frontend**, and **database** panes.
* Press `i` (or `Ctrl+a`) to focus the interactive `database` (`psql`) terminal; press `Ctrl+a` again to return to the sidebar.
* Press `r` to restart the selected process, or `q` to stop all processes and exit.

### Option B: Individual Commands (No `mprocs` Required)
You can also run each service in its own terminal without installing `mprocs`:

```bash
make run_database      # Start Postgres (port 5433), apply migrations, and load seed data
make run_backend       # Start Spring Boot backend (port 8081) with live reload
make run_frontend      # Start Vite frontend dev server (port 5176)
make connect_database  # Open interactive psql session
```
