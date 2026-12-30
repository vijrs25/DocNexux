"""Conservative local document subtype and labelled-field recognition.
No inferred or invented values. Original content remains unchanged.
"""
import re,unicodedata,json
from datetime import date,datetime
from pathlib import Path
CATALOG=json.loads((Path(__file__).parent/'document_types.json').read_text(encoding='utf-8'))
DEFAULTS={c:types[-1] for c,types in CATALOG.items()}

def normalize(text):
    return ' '.join(unicodedata.normalize('NFKC',text).casefold().split())
def has(n,pattern):return bool(re.search(pattern,n,re.I))
def recognize_type(text,category):
    n=normalize(text)
    # Specific labels are evidence; a generic number or incidental reference is not.
    if category=='Identity':
        tests=[('Aadhaar Card',r'\b(?:aadhaar|aadhar|uidai|unique identification authority)\b|आधार'),
          ('PAN Card',r'\b(?:permanent account number|pan card)\b|स्थायी लेखा संख्या'),
          ('Passport',r'\bpassport\b'),('Driving Licence',r'\bdriving licen[cs]e\b'),('Voter ID',r'\b(?:voter id|elector(?:s)? photo identity card|epic number)\b')]
    elif category=='Education':
        marks=has(n,r'\b(?:mark\s*sheet|statement of marks|marks statement|statement of grades|grade sheet|grade card|score card|marks obtained|grades obtained)\b|अंकपत्र')
        exam=has(n,r'\b(?:examination|exam|certificate)\b')
        twelve=has(n,r'\b(?:senior secondary|higher secondary|class\s*[:.\-]?\s*(?:xii|12(?:th)?)\b|standard\s*[:.\-]?\s*(?:xii|12(?:th)?)\b|grade\s*[:.\-]?\s*(?:xii|12(?:th)?)\b|12th|intermediate examination|hsc examination|all india senior school certificate)\b|बारहवीं')
        ten=has(n,r'\b(?:class\s*[:.\-]?\s*(?:x|10(?:th)?)\b|standard\s*[:.\-]?\s*(?:x|10(?:th)?)\b|grade\s*[:.\-]?\s*(?:x|10(?:th)?)\b|10th|secondary school certificate|all india secondary school examination|ssc examination)\b|दसवीं') or (has(n,r'\bsecondary (?:school )?examination\b') and not twelve)
        if marks and (ten or twelve):
            if ten and twelve:return DEFAULTS[category],'Conflicting class cues'
            return ('12th Marksheet' if twelve else '10th Marksheet'),'Class/examination + marks or certificate evidence'
        if marks and has(n,r'\b(?:semester|sem\s*[:.-]?\s*\d+)\b'):return 'Semester Marksheet','Semester + marks evidence'
        if marks:return 'Marksheet (class unspecified)','Marksheet evidence; class not clear'
        tests=[('Academic Transcript',r'\b(?:academic transcript|official transcript|transcript)\b'),('Diploma Certificate',r'\b(?:diploma certificate|awarded the diploma)\b'),('Degree Certificate',r'\b(?:degree certificate|degree of bachelor|degree of master|awarded the degree|conferred the degree)\b')]
    elif category=='Employment':
        tests=[('Salary Slip',r'\b(?:salary slip|pay\s*slip|pay statement)\b'),('Experience Letter',r'\b(?:experience letter|experience certificate|certificate of employment)\b'),('Relieving Letter',r'\brelieving letter\b'),('Appointment Letter',r'\bappointment letter\b'),('Offer Letter',r'\b(?:offer letter|offer of employment)\b')]
    elif category=='Banking':
        tests=[('Cancelled Cheque',r'\b(?:cancelled|canceled)\s+cheque\b'),('Passbook',r'\bpass\s*book\b'),('Bank Statement',r'\b(?:bank statement|account statement|statement of account)\b')]
    elif category=='Medical':
        tests=[('Discharge Summary',r'\b(?:discharge summary|hospital discharge)\b'),('Blood Report',r'\b(?:blood report|blood test|complete blood count|haemogram|hemogram|haematology|hematology)\b'),('Prescription',r'\bprescription\b'),('Lab Report',r'\b(?:lab report|laboratory report|test report)\b'),('Medical Report',r'\bmedical report\b')]
    elif category=='Insurance':
        tests=[('Vehicle Insurance',r'\b(?:vehicle insurance|motor insurance|motor policy)\b'),('Health Insurance',r'\b(?:health insurance|mediclaim|health policy)\b'),('Life Insurance',r'\b(?:life insurance|term insurance|life policy)\b')]
    elif category=='Invoices':
        tests=[('Electricity Bill',r'\b(?:electricity bill|electricity charges|units consumed)\b'),('Tax Invoice',r'\btax invoice\b'),('Invoice',r'\binvoice\b'),('Receipt',r'\breceipt\b')]
    elif category=='Legal':
        tests=[('Affidavit',r'\baffidavit\b'),('Legal Notice',r'\blegal notice\b'),('Agreement',r'\b(?:agreement|lease deed|contract)\b')]
    elif category=='Travel':
        tests=[('Boarding Pass',r'\bboarding pass\b'),('Train Ticket',r'\b(?:train ticket|railway ticket|train number)\b'),('Flight Ticket',r'\b(?:flight ticket|flight number|air ticket)\b')]
    else:return DEFAULTS.get(category,'Unknown document'),'Metadata only' if category=='Technical files' else 'Insufficient evidence'
    for name,pattern in tests:
        if has(n,pattern):return name,'Specific document wording'
    return DEFAULTS[category],'Subtype not established'

def field(text,labels):
    # Preserve lines. Only explicit labels; never take arbitrary adjacent paragraphs as names.
    for label in labels:
        p=r'(?im)^\s*(?:'+label+r')\s*(?:[:：=\-]\s*|\s{2,})([^\n\r]{1,120})'
        m=re.search(p,text)
        if m:
            val=m.group(1).strip(' \t:;|')
            # Stop at a second labelled field on the same line.
            val=re.split(r'\s{2,}(?=[A-Za-z][\w ]{1,25}:)',val,maxsplit=1)[0]
            if val:return val[:100]
    return ''

def as_date(raw):
    # Indian printed dates are usually day/month/year. Strict full date only.
    if not raw:return ''
    m=re.search(r'(?<!\d)(\d{4}[-/]\d{1,2}[-/]\d{1,2}|\d{1,2}[-/.]\d{1,2}[-/.]\d{4}|\d{1,2}\s+[A-Za-z]{3,9}\s+\d{4})(?!\d)',raw)
    if not m:return ''
    s=m.group(1)
    for fmt in ('%Y-%m-%d','%Y/%m/%d','%d/%m/%Y','%d-%m-%Y','%d.%m.%Y','%d %b %Y','%d %B %Y'):
        try:return datetime.strptime(s,fmt).date().isoformat()
        except ValueError:pass
    return ''

def masked(text,document_type):
    pattern={'Aadhaar Card':r'(?<!\d)\d{4}[ -]?\d{4}[ -]?\d{4}(?!\d)','PAN Card':r'(?<![A-Z0-9])[A-Z]{5}\d{4}[A-Z](?![A-Z0-9])'}.get(document_type)
    if pattern:
        m=re.search(pattern,text,re.I)
        if m:return '••••'+re.sub(r'[^A-Za-z0-9]','',m.group(0))[-4:].upper()
    value=field(text,[r'passport\s*(?:no\.?|number)',r'document\s*(?:no\.?|number)',r'policy\s*(?:no\.?|number)',r'licen[cs]e\s*(?:no\.?|number)',r'roll\s*(?:no\.?|number)',r'account\s*(?:no\.?|number)',r'certificate\s*(?:no\.?|number)'])
    val=re.sub(r'[^A-Za-z0-9]','',value)
    return '••••'+val[-4:] if len(val)>=4 else ''

def extract(text,category,document_type,filename):
    owner=field(text,[r'(?:student|candidate|holder|patient|employee|insured|policyholder|account holder|customer|full)\s+name',r'name of (?:student|candidate|holder|patient|employee|insured|account holder)',r'name',r'नाम'])
    if owner and (len(owner)>80 or any(c.isdigit() for c in owner) or len(owner.split())>10 or ':' in owner):owner=''
    authority=field(text,[r'(?:issuing authority|issuing organization|issued by|board|university|institution|insurer|bank|hospital|employer)',r'जारीकर्ता'])
    if not authority:
        n=normalize(text)
        for term,display in [('central board of secondary education','CBSE'),('council for the indian school certificate examinations','CISCE'),('unique identification authority of india','UIDAI'),('income tax department','Income Tax Department')]:
            if term in n:authority=display;break
    issue=as_date(field(text,[r'(?:date of issue|issue date|issued on|date issued|policy start date)']))
    expiry=as_date(field(text,[r'(?:date of expiry|expiry date|expiration date|valid until|valid till|valid up to|valid upto|policy end date|expiry)']))
    yr=field(text,[r'(?:examination year|exam year|passing year|year of passing|academic year|year)'])
    # Never take a random year from the file name or a date of birth.
    m=re.search(r'(?<!\d)(19\d{2}|20\d{2}|2100)(?!\d)',yr)
    year=m.group(1) if m else (issue[:4] if issue else '')
    if not year and category=='Education':
        m=re.search(r'(?i)\b(?:examination|exam)\s*[-,:]?\s*(19\d{2}|20\d{2})\b',text)
        if m:year=m.group(1)
    percentage='';marks=''
    if category=='Education':
        v=field(text,[r'(?:overall\s+percentage|aggregate\s+percentage|percentage|aggregate)'])
        m=re.match(r'\s*(\d{1,3}(?:\.\d{1,2})?)\s*%?\s*$',v)
        if m and float(m.group(1))<=100:percentage=m.group(1)
        v=field(text,[r'(?:total\s+marks\s+obtained|marks\s+obtained|total\s+marks)'])
        m=re.fullmatch(r'\s*(\d{1,5})\s*(?:/|out of)\s*(\d{1,5})\s*',v,re.I)
        if m and 0<int(m.group(2)) and int(m.group(1))<=int(m.group(2)):marks=m.group(1)+'/'+m.group(2)
    return dict(owner=owner,authority=authority,year=year,issueDate=issue,expiryDate=expiry,documentNumber=masked(text,document_type),percentage=percentage,marks=marks)

def recognize(text,category,filename):
    subtype,evidence=recognize_type(text,category);meta=extract(text,category,subtype,filename)
    name=Path(filename).stem if subtype in ('Unknown document','Technical file') or '(unspecified)' in subtype or 'unspecified)' in subtype else subtype.replace(' ','_')+('_'+meta['year'] if meta['year'] else '')
    return dict(documentType=subtype,typeEvidence=evidence,metadata=meta,suggestedName=name+Path(filename).suffix)

# Filename hints are deliberately provisional. Split CamelCase and separators, never match
# a short acronym inside an unrelated word (e.g. "panel" is not PAN).
FILENAME_HINTS = [
 ('Identity','Driving Licence',r'\b(?:driving\s*licen[cs]e|driver[ s]*licen[cs]e|driving\s*lic)\b'),
 ('Identity','Aadhaar Card',r'\b(?:aadhaar|aadhar|adhar|uidai)\b'),
 ('Identity','PAN Card',r'\b(?:pan\s*card|pan|permanent account number)\b'),
 ('Identity','Passport',r'\bpassport\b'),
 ('Identity','Voter ID',r'\b(?:voter\s*id|voter\s*card|epic\s*card)\b'),
 ('Education','12th Marksheet',r'\b(?:12(?:th)?|xii|higher secondary|senior secondary|hsc)\b.*\b(?:mark\s*sheet|marks|result|certificate)\b|\b(?:mark\s*sheet|marks|result)\b.*\b(?:12(?:th)?|xii)\b'),
 ('Education','10th Marksheet',r'\b(?:10(?:th)?|x|ssc)\b.*\b(?:mark\s*sheet|marks|result|certificate)\b|\b(?:mark\s*sheet|marks|result)\b.*\b(?:10(?:th)?|x)\b'),
 ('Education','Semester Marksheet',r'\b(?:semester|sem)\s*\d*\b.*\b(?:mark\s*sheet|marks|result)\b'),
 ('Education','Degree Certificate',r'\b(?:degree\s*certificate|degree)\b'),
 ('Education','Diploma Certificate',r'\bdiploma\b'),
 ('Education','Academic Transcript',r'\btranscript\b'),
 ('Employment','Offer Letter',r'\boffer\s*letter\b'),
 ('Employment','Appointment Letter',r'\bappointment\s*letter\b'),
 ('Employment','Experience Letter',r'\bexperience\s*(?:letter|certificate)\b'),
 ('Employment','Relieving Letter',r'\brelieving\s*letter\b'),
 ('Employment','Salary Slip',r'\b(?:salary\s*slip|pay\s*slip)\b'),
 ('Banking','Bank Statement',r'\bbank\s*statement\b'),
 ('Banking','Passbook',r'\bpass\s*book\b'),
 ('Banking','Cancelled Cheque',r'\bcancell?ed\s*cheque\b'),
 ('Medical','Blood Report',r'\bblood\s*(?:report|test)\b'),
 ('Medical','Prescription',r'\bprescription\b'),
 ('Medical','Lab Report',r'\blab\s*report\b'),
 ('Medical','Discharge Summary',r'\bdischarge\s*summary\b'),
 ('Insurance','Health Insurance',r'\bhealth\s*insurance\b'),
 ('Insurance','Life Insurance',r'\blife\s*insurance\b'),
 ('Insurance','Vehicle Insurance',r'\b(?:vehicle|motor)\s*insurance\b'),
 ('Invoices','Electricity Bill',r'\belectricity\s*bill\b'),
 ('Invoices','Tax Invoice',r'\btax\s*invoice\b'),
 ('Invoices','Invoice',r'\binvoice\b'),
 ('Legal','Affidavit',r'\baffidavit\b'),
 ('Legal','Agreement',r'\bagreement\b'),
 ('Travel','Boarding Pass',r'\bboarding\s*pass\b'),
 ('Travel','Flight Ticket',r'\bflight\s*ticket\b'),
 ('Travel','Train Ticket',r'\btrain\s*ticket\b'),
]
def filename_hint(filename):
    stem=Path(filename).stem
    stem=re.sub(r'([a-z0-9])([A-Z])',r'\1 \2',stem)
    stem=re.sub(r'([A-Z])([A-Z][a-z])',r'\1 \2',stem)
    n=normalize(re.sub(r'[^\w]+|_',' ',stem))
    hits=[(category,subtype) for category,subtype,pattern in FILENAME_HINTS if has(n,pattern)]
    if ('Invoices','Tax Invoice') in hits and ('Invoices','Invoice') in hits:hits.remove(('Invoices','Invoice'))
    return hits[0] if len(hits)==1 else None

def recognize_with_filename(text,category,filename):
    result=recognize(text,category,filename)
    hint=filename_hint(filename)
    if category=='Technical files' or not hint:return result
    hinted_cat,hinted_type=hint
    actual=result['documentType']
    generic=actual=='Unknown document' or 'unspecified' in actual
    # Conflicting exact content wins, but the copy remains marked for review.
    if not generic and (hinted_cat,hinted_type)!=(category,actual):
        result['typeEvidence']='Content/filename conflict — review'
        result['reviewRequired']=True
    elif generic:
        result=recognize(text,hinted_cat,filename)
        result['documentType']=hinted_type
        result['metadata']=extract(text,hinted_cat,hinted_type,filename)
        result['typeEvidence']='Filename match — review'
        result['category']=hinted_cat
        result['evidence']='Filename hint (unverified)'
        result['reviewRequired']=True
    if result.get('reviewRequired'):
        result['priority']='Review'
        year=result['metadata'].get('year','')
        result['suggestedName']=result['documentType'].replace(' ','_')+('_'+year if year else '')+'_Review'+Path(filename).suffix
    return result
