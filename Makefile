.PHONY: run-dev run-db-dev run-backend-dev run-frontend-dev test-e2e \
	test-backend test-frontend release-check check-version check-cliff release-commit release release-tag

# Starts DB, backend and frontend. Backend and frontend run in parallel (-j2),
# both write their logs to this terminal. Ctrl+C stops both; the DB container keeps running.

# print_c: green status line. $(call) splits its arguments at commas, so keep commas out of the text.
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
	cd frontend && E2E_FRESH_SERVERS=$(E2E_FRESH_SERVERS) npm run test:e2e

# --- Release -------------------------------------------------------------------------------------
# 1. make release VERSION=1.2.0 BRANCHES="develop/a develop/b"
#      release/v1.2.0 from origin/main, merges BRANCHES, runs release-check, commits the version
#      (frontend/package.json, shown in the footer) and CHANGELOG.md (git-cliff, config in cliff.toml),
#      then pushes the branch (CI runs).
# 2. Open and merge the PR release/v1.2.0 -> main on GitHub (merging deploys to prod).
# 3. make release-tag VERSION=1.2.0
#      tags the merged state of main as v1.2.0 and pushes the tag.

RELEASE_BRANCH = release/v$(VERSION)

test-backend:
	@$(call print_c, "--> backend tests...")
	cd backend && ./mvnw --batch-mode clean verify

test-frontend:
	@$(call print_c, "--> frontend tests + build...")
	cd frontend && npm test && npm run build

# Everything a release must pass locally; the e2e part needs Docker for the DB and free ports
# 8080/8081 (stop `make run-dev` first), so it tests this checkout and not a running dev server.
release-check: test-backend test-frontend
	$(MAKE) test-e2e E2E_FRESH_SERVERS=1

check-cliff:
	@command -v git-cliff >/dev/null \
		|| { echo "git-cliff not found, see https://git-cliff.org/docs/installation"; exit 1; }

# Sets the app version (frontend/package.json, shown in the footer), regenerates CHANGELOG.md with the
# current commits filed under v$(VERSION) and commits both as chore(release).
release-commit: check-version check-cliff
	@$(call print_c, "--> version + changelog for v$(VERSION)...")
	cd frontend && npm version $(VERSION) --no-git-tag-version --allow-same-version
	git cliff --tag v$(VERSION) -o CHANGELOG.md
	git add CHANGELOG.md frontend/package.json frontend/package-lock.json
	git commit -m "chore(release): v$(VERSION)"

check-version:
	@echo "$(VERSION)" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$$' \
		|| { echo "VERSION=MAJOR.MINOR.PATCH required, e.g. make release VERSION=1.2.0"; exit 1; }

release: check-version check-cliff
	@test -n "$(BRANCHES)" || { echo 'BRANCHES="develop/a develop/b" required'; exit 1; }
	@test -z "$$(git status --porcelain)" || { echo "Working tree not clean"; exit 1; }
	@! git rev-parse -q --verify "refs/tags/v$(VERSION)" >/dev/null || { echo "Tag v$(VERSION) exists"; exit 1; }
	@! git rev-parse -q --verify "refs/heads/$(RELEASE_BRANCH)" >/dev/null || { \
		echo "$(RELEASE_BRANCH) already exists. To continue it instead of recreating it:"; \
		echo "  git checkout $(RELEASE_BRANCH) && make release-check release-commit VERSION=$(VERSION) && git push -u origin $(RELEASE_BRANCH)"; \
		exit 1; }
	@$(call print_c, "--> create $(RELEASE_BRANCH) from origin/main...")
	git fetch origin
	git checkout --no-track -b $(RELEASE_BRANCH) origin/main
	for b in $(BRANCHES); do \
		git merge --no-ff "$$b" -m "Merge branch '$$b' into $(RELEASE_BRANCH)" || exit 1; \
	done
	$(MAKE) release-check
	$(MAKE) release-commit VERSION=$(VERSION)
	git push -u origin $(RELEASE_BRANCH)
	@$(call print_c, "--> next: open + merge PR $(RELEASE_BRANCH) -> main; then make release-tag VERSION=$(VERSION)")

release-tag: check-version
	git fetch origin --tags
	@git merge-base --is-ancestor origin/$(RELEASE_BRANCH) origin/main \
		|| { echo "$(RELEASE_BRANCH) is not merged into main yet"; exit 1; }
	git tag -a v$(VERSION) origin/main -m "Release v$(VERSION)"
	git push origin v$(VERSION)
