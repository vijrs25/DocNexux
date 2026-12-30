"""Run with AI environment: python ai/test_document_engine.py"""
import unittest
from document_engine import classify,priority
class DocumentRules(unittest.TestCase):
    def test_identity(self):
        cat,_,_=classify('Sample passport number and date of birth')
        self.assertEqual((cat,priority(cat)),('Identity','High'))
    def test_other_documents(self):
        for text,category in [('UNIVERSITY DEGREE CERTIFICATE CGPA','Education'),('BANK STATEMENT OPENING BALANCE CLOSING BALANCE','Banking'),('Medical report patient diagnosis hospital','Medical'),('TAX INVOICE GSTIN total amount','Invoices'),('EMPLOYMENT OFFER LETTER employee id salary','Employment')]:
            self.assertEqual(classify(text)[0],category)
    def test_unknown(self):
        self.assertEqual(classify('Hello world')[0],'Needs review')
        self.assertEqual(priority('Technical files'),'Low')
        self.assertEqual(priority('Needs review'),'Review')
if __name__=='__main__':unittest.main()
