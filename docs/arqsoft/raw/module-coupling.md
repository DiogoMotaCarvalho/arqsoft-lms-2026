Rows import from columns (number of import statements).

| from \ to | auth | author | book | bootstrapping | configuration | exceptions | external | genre | lending | notification | reader | shared | user |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| auth |  |  |  |  |  |  |  |  |  |  |  |  | 5 |
| author |  |  | 8 |  |  | 3 |  |  |  |  |  | 9 |  |
| book |  | 6 |  |  |  | 5 |  | 5 | 1 |  | 4 | 10 | 2 |
| bootstrapping |  | 2 | 2 |  |  | 1 |  | 4 | 2 |  | 5 | 2 | 4 |
| configuration |  |  |  |  |  |  |  |  | 1 |  |  | 1 | 2 |
| exceptions |  |  |  |  |  |  |  |  |  |  |  |  |  |
| external |  |  |  |  |  |  |  |  |  |  |  |  |  |
| genre |  |  | 6 |  |  | 2 |  |  | 1 |  |  | 5 |  |
| lending |  |  | 4 |  |  | 3 |  |  |  |  | 8 | 10 | 3 |
| notification |  |  |  |  |  |  |  |  | 4 |  |  |  |  |
| reader |  |  |  |  |  | 4 | 1 | 5 | 4 |  |  | 9 | 10 |
| shared |  | 1 | 1 |  |  | 2 |  |  | 1 |  | 1 |  |  |
| user |  |  |  |  |  | 3 |  |  |  |  |  | 9 |  |

Bidirectional module pairs (direct cycles):

- authormanagement <-> bookmanagement (8 / 6)
- authormanagement <-> shared (9 / 1)
- bookmanagement <-> genremanagement (5 / 6)
- bookmanagement <-> lendingmanagement (1 / 4)
- bookmanagement <-> shared (10 / 1)
- lendingmanagement <-> readermanagement (8 / 4)
- lendingmanagement <-> shared (10 / 1)
- readermanagement <-> shared (9 / 1)
