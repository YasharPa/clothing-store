package common;

/** The kinds of requests a client can send to the server. */
public enum RequestType {
    /** Payload: Credentials. The server answers with the logged-in User, or an error. */
    LOGIN,
    /** No payload. Logs out the user of this connection right away. */
    LOGOUT,
    /** Payload: NewAccount. Creates a user. Only an ADMIN may do this. */
    ADD_USER,
    /** Payload: a String. The server sends the same text back. Needs a logged-in user. */
    ECHO,
    /** No payload. The answer's data is an ArrayList of Customer. */
    GET_CUSTOMERS,
    /** Payload: a String (the customer's ID). The answer's data is a Customer. */
    GET_CUSTOMER,
    /** Payload: CustomerForm. Registers a customer. */
    ADD_CUSTOMER,
    /** Payload: CustomerForm (the type is ignored). Updates the name and phone of a customer. */
    UPDATE_CUSTOMER,
    /** Payload: ReportRequest. The answer's data is a ReportResult. */
    GET_REPORT,
    /** Payload: LogQuery. The answer's data is an ArrayList of LogEntry. Admin or shift manager only. */
    GET_LOGS,
    /** Payload: a String (a branch name) or null for your own branch. The answer's data is an ArrayList of StockItem. */
    GET_INVENTORY,
    /** Payload: SaleForm. Sells from your branch, records the sale and updates the customer. Cashier or shift manager. */
    SELL_ITEM,
    /** Payload: StockChange. Buys stock for your branch. Shift manager only. */
    RESTOCK_ITEM,
    /** No payload. The answer's data is an ArrayList of String, one per branch: "number - name". */
    GET_BRANCHES,
    /** No payload. The answer's data is an ArrayList of Employee: every employee, without passwords. Admin only. */
    GET_EMPLOYEES,
    /** Payload: NewEmployee. Creates an employee account; the answer's data is the saved Employee. Admin only. */
    ADD_EMPLOYEE,
    /** Payload: Employee (found by its username). Updates the details; the answer's data is the saved Employee. Admin only. */
    UPDATE_EMPLOYEE,
    /** Payload: a String (the username). Deletes the employee's account. Admin only. */
    DELETE_EMPLOYEE,
    /** Payload: Credentials (the employee's username and the NEW password). Admin only. */
    RESET_PASSWORD,
    /** Payload: PasswordChange (the current and the new password). Changes the password of the logged-in user. */
    CHANGE_MY_PASSWORD,
    /** No payload. The answer's data is the PasswordPolicy in force. Needs a logged-in user. */
    GET_PASSWORD_POLICY,
    /** Payload: PasswordPolicy. Replaces the password policy. Admin only. */
    SET_PASSWORD_POLICY
}
