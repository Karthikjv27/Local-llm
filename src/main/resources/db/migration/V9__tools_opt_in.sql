-- Tool proposals are opt-in: small local models often answer with raw tool JSON when tools are
-- offered, so a normal chat never offers them unless the user turns tools on for the turn.

alter table user_settings
    alter column tools_enabled set default false;
