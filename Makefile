# Gracefully handle missing local environment configurations in CI/CD
-include .env
-include .env.local
ifneq ($(wildcard .env),)
    export $(shell sed 's/=.*//' .env)
endif
ifneq ($(wildcard .env.local),)
    export $(shell sed 's/=.*//' .env.local)
endif

.PHONY: all run run_database connect_database backup_database restore_database run_backend run_frontend test lint

all: run

run:
	@command -v mprocs >/dev/null 2>&1 || { echo "mprocs is not installed. Run: brew install mprocs"; exit 1; }
	@if command -v caffeinate >/dev/null 2>&1; then \
		caffeinate -is mprocs --config mprocs.json; \
	else \
		echo "caffeinate not found; running mprocs without sleep prevention."; \
		mprocs --config mprocs.json; \
	fi

run_database:
	@echo "Starting the database on port $(POSTGRES_PORT)..."
	@$(MAKE) -C database all

connect_database:
	@echo "Connecting to the database CLI..."
	@$(MAKE) -C database connect_database

backup_database:
	@$(MAKE) -C database backup_database

restore_database:
	@$(MAKE) -C database restore_database BACKUP_FILE="$(BACKUP_FILE)" FORCE="$(FORCE)"

run_backend:
	@echo "Launching backend development server..."
	@$(MAKE) -C backend dev

run_frontend:
	@echo "Launching frontend development server..."
	@$(MAKE) -C frontend dev

test:
	@echo "Running backend test suites..."
	@$(MAKE) -C backend test
	@echo "Running frontend test suites..."
	@$(MAKE) -C frontend test

lint:
	@echo "Linting backend source code..."
	@$(MAKE) -C backend lint
	@echo "Linting frontend source code..."
	@$(MAKE) -C frontend lint
