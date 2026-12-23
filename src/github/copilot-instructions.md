
# PROJECT DEVELOPMENT RULES

## General
- Inspect existing code before making changes.
- Understand the architecture before implementing features.
- Preserve working functionality.
- Avoid unnecessary rewrites.
- Follow existing coding conventions.
- Prefer maintainable and modular code.

## Autonomous Development
- Work autonomously on approved tasks.
- Inspect relevant files before implementation.
- Create a short implementation plan for significant tasks.
- Implement the requested functionality.
- Run relevant tests.
- Fix issues caused by your changes.
- Report completed work and remaining issues.

Do not stop after providing suggestions or code examples.
Complete the implementation when safe.

## Backend and APIs
- Follow REST API best practices.
- Validate incoming requests.
- Use consistent error handling.
- Implement appropriate authentication.
- Enforce authorization on the server.
- Avoid exposing sensitive information.

## Databases
- Inspect schemas before making changes.
- Use migrations for schema modifications.
- Preserve existing data.
- Use appropriate indexes and constraints.
- Avoid destructive database operations.
- Use transactions when appropriate.

## Firebase
- Follow Firestore security best practices.
- Never expose service account credentials.
- Validate security rules.
- Use Firebase Emulator Suite when possible.

## Supabase and PostgreSQL
- Use Row Level Security when appropriate.
- Review database permissions.
- Never expose service-role keys.
- Use parameterized queries.
- Test migrations locally.

## Cloudflare Workers
- Follow Workers runtime conventions.
- Use environment bindings correctly.
- Protect secrets.
- Validate incoming requests.
- Test locally before deployment.

## Security
- Never commit API keys or credentials.
- Never bypass authentication.
- Never weaken security rules to make tests pass.
- Never expose environment variables.
- Treat user input as untrusted.

## Testing
- Run relevant automated tests.
- Run linting and type checking when available.
- Test error scenarios.
- Do not claim tests passed unless they ran.
- Explain any tests that could not be executed.

## Approval Requirements
- Never deploy to production without approval.
- Never delete production data.
- Never execute destructive database commands without approval.
- Never modify production security policies without approval.

## Final Report
After completing a task, explain:
1. What was implemented.
2. Files created or modified.
3. Database and API changes.
4. Tests executed and results.
5. Security considerations.
6. Remaining issues.
