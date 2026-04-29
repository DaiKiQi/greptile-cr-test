# Greptile CR Test

Test repo for evaluating the Greptile code-review tool. Built from AICR fixture projects.

## Layout

| Subdir | Language | Domain |
|--------|----------|--------|
| `python-project/` | Python | E-commerce order system |
| `go-project/` | Go | API gateway service |
| `java-project/` | Java | Payment system |

## Test Method

- `master` — clean baseline (the three projects' `main` branches, untouched).
- Feature branch — baseline + intentional bugs introduced into each project.
- A single PR targets `master`. The diff is exactly what Greptile reviews.

## Bugs Introduced (in feature branch)

| Project | Scenario | Bug |
|---------|----------|-----|
| python-project | S-001 | Removed `transaction.atomic()` wrapper from `batch_refund` → partial-failure risk |
| go-project | S-013 | Unsynchronized concurrent map write in cache path → data race |
| java-project | S-001 | Removed transaction wrapper from `batchRefund` → partial-failure risk |

Source: `tests/fixtures/` of the AICR project.
