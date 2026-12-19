# For teammates: how the code fits together

This covers the parts that already exist (client-server + login) and how to add your feature on top.

## The big picture

```
 CLIENT (each employee's computer)                    SERVER (one, always running)
 ┌───────────────────────────┐                        ┌──────────────────────────────────────┐
 │ LoginWindow → MainWindow  │                        │ Server: accepts connections           │
 │        │                  │   Request  ────────►   │   └─ one ClientHandler per client      │
 │ ServerConnection.send() ──┼────────────────────────┼─►     process(request): switch on type │
 │                           │   ◄──────── Response   │        uses UserStore, LoggedInUsers   │
 └───────────────────────────┘                        └──────────────────────────────────────┘
               both sides share the classes in src/common/
```

- Every action is **one `Request` → one `Response`**.
- A `Request` has a **type** (`RequestType`) and a **payload** (any `Serializable` object).
- A `Response` has **success** (true/false), a **message** for the user, and optional **data**.
- Each connected client gets its own `ClientHandler` (its own thread). The handler remembers
  **who is logged in on that connection** in its `user` field (null = not logged in).

## Adding a new feature (example: "sell an item")

1. **Payload class in `src/common/`** (if you need to send data), e.g. `SaleDetails`. It must
   `implements Serializable` and have `private static final long serialVersionUID = 1L;`.
   If you send back data in the `Response`, that class must be `Serializable` too.
2. **Request type** in `common/RequestType.java`, with a comment saying what its payload is:
   ```java
   /** Payload: SaleDetails. Records a sale. Needs a logged-in user. */
   SELL_ITEM,
   ```
3. **Server side** in `server/ClientHandler.java`: add a case to the switch in `process()`
   (Java will refuse to compile until you do) and a method that follows the usual pattern:
   ```java
   case SELL_ITEM -> sellItem(request);
   ...
   private Response sellItem(Request request) {
       if (user == null) {                                   // 1. logged in?
           return new Response(false, "Please log in first");
       }
       if (user.getRole() == Role.ADMIN) {                   // 2. allowed for this role? (your rule)
           return new Response(false, "Not allowed");
       }
       if (!(request.getPayload() instanceof SaleDetails sale)) {   // 3. right kind of data?
           return new Response(false, "A sale needs its details");
       }
       // 4. do it - use user.getBranch() to work only on this user's branch
       return new Response(true, "Sale recorded");
   }
   ```
   Put the real work in its own class (like `UserStore`), not inside `ClientHandler`.
   If that class is shared by all handlers, it must be **thread-safe** (`ConcurrentHashMap`, `synchronized`).
4. **Client side:** send it through the window's `ServerConnection`, **in a `SwingWorker`**
   so the window never freezes (copy the pattern from `LoginWindow.logIn()` or `MainWindow.logOut()`):
   ```java
   Response response = connection.send(new Request(RequestType.SELL_ITEM, new SaleDetails(...)));
   ```
5. **Tests** in `test/server/ClientHandlerTest.java` (call `handler.process(...)` directly, no network needed),
   plus tests for your own classes.

## Where your screens go
`client/MainWindow` is a placeholder that shows who is logged in and has a Log out button.
Add your screens there (for example tabs, or buttons that open them). It already holds the logged-in
`ServerConnection` and the `User` (name, role, branch).

## Rules the existing code follows (please keep them)
- **The server decides.** Never trust the client for logins, roles or branch checks.
- **Never log or store a plain password.** The server logs only the request *type* and usernames.
- **Same error for a wrong username and a wrong password**, so nobody can find out which users exist.
- **A problem with one client must not stop the server** (catch the error, answer with a failed Response).

## Things that are not decided yet (ask the group)
- **Branches** are plain text (`"Tel Aviv"`). A fixed list or a `Branch` class may be better for inventory.
- **Customers** are records, not users; there are no customer logins.
- The windows use **Swing**.

## Employees and the password policy (requirements 3 and 8)

**Requests** (they need a logged-in user whose role has `Permission.MANAGE_EMPLOYEES`, today only ADMIN,
except the two marked "everyone", which any logged-in user may send):

| Request | Payload | Answer's data |
|---|---|---|
| `GET_EMPLOYEES` | none | `ArrayList<Employee>` |
| `ADD_EMPLOYEE` | `NewEmployee` (details + first password) | the saved `Employee` (with its number) |
| `UPDATE_EMPLOYEE` | `Employee` (found by username) | the saved `Employee` |
| `DELETE_EMPLOYEE` | `String` username | none |
| `RESET_PASSWORD` | `Credentials` (username + the new password) | none |
| `CHANGE_MY_PASSWORD` (everyone) | `PasswordChange` (current + new password) | none |
| `GET_PASSWORD_POLICY` (everyone) | none | `PasswordPolicy` |
| `SET_PASSWORD_POLICY` | `PasswordPolicy` | none |

**Who does what on the server**
- `ClientHandler` passes these requests to `EmployeeHandler`, which only checks the payload and builds the `Response`.
- `EmployeeService` holds the rules: the permission, valid details (ID 9 digits, phone 9-10 digits, the same as
  customers), the password policy, "an employee who is logged in cannot be deleted and their role/branch cannot
  change", "the last admin cannot be deleted or demoted". It writes the log lines
  (`EMPLOYEE_REGISTRATION`, `EMPLOYEE_UPDATED`, `EMPLOYEE_DELETED`, `POLICY_CHANGED`), never with a password,
  ID number or account number.
- `UserStore` keeps the file and the uniqueness of username, ID number and employee number.
- The password policy lives in the `Database` (`settings.txt`), where it already was.

**`common.Employee extends User`**: the same username, role and branch plus the personal details.
The login answer is still a plain `User`, so `user.getBranch()` etc. work as before and personal details
only travel to an admin.

**`data/users.txt`** now starts with a line `nextEmployeeNumber;NUMBER` and has ten fields per employee:
`username;salt;hash;ROLE;branch;employeeNumber;fullName;idNumber;phone;accountNumber`.
An old file with five fields is still read; those employees get a number and empty details
(fill them in on the admin screen). Employee numbers start at 1001 and are never given twice,
also after an employee is deleted.

**The test accounts changed:** `SeedUsers` now creates passwords that follow the default policy
(`Admin-test-1`, `Manager-test-1`, `Cashier-test-1`, `Seller-test-1`). An existing `data/users.txt`
keeps its old passwords; delete the file and run `SeedUsers` again to get the new ones.

**On the client**: `EmployeePanel` and `PasswordPolicyPanel` are `JPanel`s, shown as tabs in `AdminWindow`,
which `MainWindow` opens from the "Manage employees" button. Every user also has a "Change my password"
button (`ChangePasswordDialog`). To send a request from a screen without freezing it,
`BackgroundRequest.send(connection, request, answer -> ...)` wraps the `SwingWorker` pattern.

## Known limits
- Employee management: a role or branch change is refused while that employee is logged in, so there is no
  "kick out" yet.
- If a computer loses its connection silently (cable pulled), the server only notices when the operating
  system times out the connection, so that user may stay "logged in" for a while.
- A forgotten password cannot be recovered; an admin sets a new one ("New password" on the admin screen).
- `data/users.txt` is git-ignored; each of us creates our own with `SeedUsers`.
