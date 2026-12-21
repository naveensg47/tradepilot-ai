# 0114 · Claude request validation and rejection handling

Proposed. Provider HTTP 400 alone does not identify the rejected parameter or account condition. Do not infer a billing problem or change model, risk or cost settings from that status. Keep the existing strong-to-standard fallback and budgets.

Trim model and effort settings. Before reserving a call check that the model is a single nonempty identifier, effort is a supported SDK value and output tokens are positive. Validate nonblank writer facts. Render setup context only inside a reserved attempt as before and refuse empty output locally. Keep SDK schema validation. These checks cannot guarantee model availability, account entitlement or context capacity.

Each adapter instance keeps only a fixed rejection category and timestamps, separately for standard and strong setup reads, reviews and game plans. Two matching HTTP 400 responses identifying billing, model or output schema within ten minutes pause that route for five minutes. The next normal request after expiry can probe recovery. Successful responses and unrelated failures reset the sequence. Requests already in flight can finish. Unknown 400s, token limits and prompt length are excluded from the shared pause. A pause can delay an otherwise viable read after the underlying issue clears. Restart clears local state.

Prefer the SDK's API message for categorization. Only fixed labels enter new rejection records. Review the category in Insights and correct the identified configuration or account issue before retrying. Existing rows without a category remain unknown. Do not share raw provider bodies, prompts, credentials or account records. A blocked read has no signal or API call charge. No extra retry or order is introduced.

Verification uses the real SDK against a loopback fixture with a dummy key. Check the first two rejection responses, the third blocked read without budget reservation, expiry, independent input failures and no raw message reflection. Roll back the application revision to remove the guard. No migration.
