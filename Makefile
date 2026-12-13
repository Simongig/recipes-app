.PHONY: run-dev run-db-dev run-backend-dev run-frontend-dev test-e2e

# Starts DB, backend and frontend. Backend and frontend run in parallel (-j2),
# both write their logs to this terminal. Ctrl+C stops both; the DB container keeps running.

define print_c
	printf "\033[0;32m%s\033[0m\n" $1
endef

test-print:
	@$(call print_c, "test")
	
run-dev: run-db-dev
	$(MAKE) -j2 run-backend-dev run-frontend-dev

run-db-dev:
	@$(call print_c, "--> run dev db...")
	docker compose up -d mongodb

run-backend-dev:
	@$(call print_c, "--> run dev backend...")
	cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

run-frontend-dev:
	@$(call print_c, "--> run dev frontend...")
	cd frontend && npm run dev

# Playwright login test against the real backend. Starts backend and Vite if they do not run yet;
# override credentials with E2E_USERNAME / E2E_PASSWORD.
test-e2e: run-db-dev
	@$(call print_c, "--> run e2e tests...")
	cd frontend && npm run test:e2e
